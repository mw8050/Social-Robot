package edu.rit.campus.backend.bridge

import com.sun.net.httpserver.*
import edu.rit.campus.backend.updater.PackageStore
import edu.rit.campus.core.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.jsonObject
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import java.util.concurrent.Executors
import javax.net.ssl.SSLContext

/** Real campus-data transport. Separate from the old v1 demonstration API; never controls movement. */
class CampusBridgeServer(
    private val settings: BridgeSettings,
    tls: SSLContext,
    host: String = "127.0.0.1",
    port: Int = settings.port,
    private val store: PackageStore = PackageStore(java.nio.file.Path.of(settings.dataDirectory)),
    private val refresh: RefreshCoordinator = RefreshCoordinator(store),
    private val conversation: ConversationBroker = ConversationBroker(),
) : AutoCloseable {
    private val cleanup=Executors.newSingleThreadScheduledExecutor()
    private val workers=Executors.newFixedThreadPool(6)
    private val server=HttpsServer.create(InetSocketAddress(host,port),16).apply {
        executor=workers
        httpsConfigurator=object:HttpsConfigurator(tls) {
            override fun configure(parameters: HttpsParameters) {
                parameters.setSSLParameters(tls.defaultSSLParameters.apply { protocols=arrayOf("TLSv1.3","TLSv1.2") })
            }
        }
    }
    val port: Int get()=server.address.port
    init {
        require(listOf(settings.accessToken,settings.adapterToken).all { it.matches(Regex("[A-Za-z0-9_-]{43}")) })
        require(settings.accessToken!=settings.adapterToken)
        server.createContext("/") { exchange ->
            try {
                val supplied=exchange.requestHeaders.getFirst("Authorization")
                val adapterPath=exchange.requestURI.path.startsWith("/v2/adapter/")
                val expected="Bearer ${if(adapterPath)settings.adapterToken else settings.accessToken}"
                if(supplied==null || supplied.length>128 || !MessageDigest.isEqual(supplied.toByteArray(),expected.toByteArray())) {
                    exchange.reply(401,offlineJson.encodeToString(BridgeError("unauthorized","Pair this tablet with the robot.")))
                } else if(exchange.requestURI.rawQuery!=null) {
                    exchange.reply(400,offlineJson.encodeToString(BridgeError("query","Unexpected query parameters.")))
                } else when(val path=exchange.requestURI.path) {
                    "/v2/health" -> if(exchange.requireMethod("GET")) exchange.reply(200,offlineJson.encodeToString(BridgeHealth(serverId=settings.serverId,agxAvailable=conversation.agxConnected())))
                    "/v2/campus-data" -> if(exchange.requireMethod("GET")) {
                        val file=store.directory.resolve("campus-data.json")
                        if(!Files.exists(file)) exchange.reply(503,offlineJson.encodeToString(BridgeError("no_data","Collect campus data on the robot first.")))
                        else {
                            // The updater replaces one file atomically. Read/validate that same byte array before sending it.
                            val bytes=Files.newInputStream(file).use(::readPackageBytes)
                            parseOfflinePackage(bytes)
                            exchange.replyBytes(200,bytes)
                        }
                    }
                    "/v2/session/open" -> exchange.jsonPost<VisitorSession,ConversationSnapshot>(conversation::open)
                    "/v2/session/poll" -> exchange.jsonPost<VisitorSession,ConversationSnapshot>(conversation::poll)
                    "/v2/session/reset" -> exchange.jsonPost<VisitorSession,BridgeAck>(conversation::reset)
                    "/v2/session/ask" -> exchange.jsonPost<TypedQuestion,ConversationSnapshot>(conversation::ask)
                    "/v2/adapter/work" -> exchange.jsonPost<AdapterHeartbeat,AdapterWork>(conversation::work)
                    "/v2/adapter/event" -> exchange.jsonPost<AdapterEvent,BridgeAck>(conversation::event)
                    "/v2/refresh" -> when(exchange.requestMethod) {
                        "GET" -> exchange.reply(200,offlineJson.encodeToString(refresh.current()))
                        "POST" -> {
                            if(exchange.requestHeaders.getFirst("Content-Type")?.substringBefore(';')?.trim()!="application/json")
                                exchange.reply(415,offlineJson.encodeToString(BridgeError("content_type","Use application/json.")))
                            else {
                                val body=exchange.requestBody.readNBytes(4097)
                                if(body.size>4096) exchange.reply(413,offlineJson.encodeToString(BridgeError("too_large","Request is too large.")))
                                else if(runCatching { offlineJson.parseToJsonElement(body.toString(Charsets.UTF_8)).jsonObject.isEmpty() }.getOrDefault(false))
                                    exchange.reply(202,offlineJson.encodeToString(refresh.start()))
                                else exchange.reply(400,offlineJson.encodeToString(BridgeError("invalid_request","Send an empty JSON object.")))
                            }
                        }
                        else -> exchange.requireMethod("GET, POST")
                    }
                    else -> exchange.reply(404,offlineJson.encodeToString(BridgeError("not_found","No such endpoint.")))
                }
            } catch (failure:ProtocolFailure) {
                exchange.reply(failure.status,offlineJson.encodeToString(BridgeError(failure.code,"The request could not be completed.")))
            } catch (_: Exception) {
                runCatching { exchange.reply(503,offlineJson.encodeToString(BridgeError("unavailable","The service is temporarily unavailable. Saved tablet data is unchanged."))) }
            } finally { exchange.close() }
        }
    }
    fun start(): CampusBridgeServer { server.start();cleanup.scheduleAtFixedRate({conversation.expire()},1,1,java.util.concurrent.TimeUnit.SECONDS);return this }
    override fun close() { server.stop(0);refresh.close();cleanup.shutdownNow();workers.shutdownNow() }
}

private fun HttpExchange.requireMethod(method:String):Boolean {
    if(requestMethod==method)return true
    responseHeaders.set("Allow",method)
    reply(405,offlineJson.encodeToString(BridgeError("method","Method not allowed.")))
    return false
}
private fun HttpExchange.reply(status:Int,body:String)=replyBytes(status,body.toByteArray(Charsets.UTF_8))
private fun HttpExchange.replyBytes(status:Int,bytes:ByteArray) {
    responseHeaders.set("Content-Type","application/json; charset=utf-8")
    responseHeaders.set("Cache-Control","no-store")
    responseHeaders.set("X-Content-Type-Options","nosniff")
    sendResponseHeaders(status,bytes.size.toLong())
    responseBody.use { it.write(bytes) }
}

private inline fun <reified T,reified R> HttpExchange.jsonPost(action:(T)->R) {
    if(!requireMethod("POST"))return
    if(requestHeaders.getFirst("Content-Type")?.substringBefore(';')?.trim()!="application/json")throw ProtocolFailure(415,"content_type")
    val body=requestBody.readNBytes(32_769)
    if(body.size>32_768)throw ProtocolFailure(413,"too_large")
    val value=try { offlineJson.decodeFromString<T>(body.toString(Charsets.UTF_8)) } catch(_:Exception) { throw ProtocolFailure(400,"invalid_request") }
    reply(200,offlineJson.encodeToString(action(value)))
}
