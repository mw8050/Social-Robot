package edu.rit.campus.core

import kotlinx.serialization.encodeToString
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.Proxy
import java.security.KeyStore
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class RobotConnectionException(val status: Int) : IOException("Robot connection returned status $status")

/** Trust this robot only. Standard hostname verification remains enabled; no redirect or cleartext fallback. */
class RobotConnection(private val pairing: RobotPairing, private val decodingDispatcher:CoroutineDispatcher=Dispatchers.Default) : AutoCloseable {
    private val certificate = validatePairing(pairing)
    private val base = pairing.baseUrl.toHttpUrl()
    private val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null);setCertificateEntry("robot",certificate) }
    private val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(keyStore) }
        .trustManagers.filterIsInstance<X509TrustManager>().single()
    private val tls = SSLContext.getInstance("TLS").apply { init(null,arrayOf(trust),null) }
    private val client = OkHttpClient.Builder().sslSocketFactory(tls.socketFactory,trust)
        .certificatePinner(CertificatePinner.Builder().add(base.host,CertificatePinner.pin(certificate)).build())
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).proxy(Proxy.NO_PROXY)
        .connectTimeout(5,TimeUnit.SECONDS).readTimeout(15,TimeUnit.SECONDS).callTimeout(30,TimeUnit.SECONDS).build()

    private suspend inline fun <reified T> decode(bytes:ByteArray):T = withContext(decodingDispatcher) {
        offlineJson.decodeFromString<T>(bytes.toString(Charsets.UTF_8))
    }
    suspend fun health(): BridgeHealth = decode<BridgeHealth>(request("/v2/health")).also {
        require(it.apiVersion==2 && it.serverId==pairing.serverId) { "Robot identity or protocol did not match" }
    }
    suspend fun downloadPackage(): ByteArray {
        val bytes=request("/v2/campus-data",limit=MAX_PACKAGE_BYTES)
        withContext(decodingDispatcher) { parseOfflinePackage(bytes) };return bytes
    }
    suspend fun startRefresh(): RefreshProgress = progress(request("/v2/refresh",post=true))
    suspend fun refreshProgress(): RefreshProgress = progress(request("/v2/refresh"))
    suspend fun openSession(value:VisitorSession):ConversationSnapshot = conversation(request("/v2/session/open",limit=1_000_000,body=offlineJson.encodeToString(value)))
    suspend fun pollSession(value:VisitorSession):ConversationSnapshot = conversation(request("/v2/session/poll",limit=1_000_000,body=offlineJson.encodeToString(value)))
    suspend fun resetSession(value:VisitorSession) { request("/v2/session/reset",body=offlineJson.encodeToString(value)) }
    suspend fun ask(value:TypedQuestion):ConversationSnapshot = conversation(request("/v2/session/ask",limit=1_000_000,body=offlineJson.encodeToString(value)))
    suspend fun adapterWork(value:AdapterHeartbeat):AdapterWork = decode(request("/v2/adapter/work",body=offlineJson.encodeToString(value)))
    suspend fun adapterEvent(value:AdapterEvent):BridgeAck = decode(request("/v2/adapter/event",body=offlineJson.encodeToString(value)))
    private suspend fun conversation(bytes:ByteArray):ConversationSnapshot = withContext(decodingDispatcher) {
        offlineJson.decodeFromString<ConversationSnapshot>(bytes.toString(Charsets.UTF_8)).also(::validateConversation)
    }
    private suspend fun progress(bytes:ByteArray):RefreshProgress = decode<RefreshProgress>(bytes).also {
        require(it.phase in setOf("idle","running","ready","partial","failed"))
    }
    private suspend fun request(path:String,post:Boolean=false,limit:Int=65_536,body:String?=null):ByteArray {
        certificate.checkValidity() // Reuse the parsed certificate; expiry is still checked on every request.
        val builder=Request.Builder().url(base.resolve(path)!!).header("Authorization","Bearer ${pairing.accessToken}")
        if(post || body!=null) builder.post((body ?: "{}").toRequestBody("application/json".toMediaType()))
        return suspendCancellableCoroutine { continuation ->
            val call=client.newCall(builder.build())
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object:Callback {
                override fun onFailure(call:Call,e:IOException) { if(!continuation.isCancelled) continuation.resumeWithException(e) }
                override fun onResponse(call:Call,response:Response) {
                    response.use {
                        if(continuation.isCancelled)return
                        try {
                            if(!response.isSuccessful)throw RobotConnectionException(response.code)
                            require(response.body?.contentType()?.subtype=="json") { "Expected JSON from robot" }
                            val source=response.body!!.source()
                            source.request(limit.toLong()+1)
                            require(source.buffer.size<=limit) { "Robot response exceeds the size limit" }
                            val bytes=source.readByteArray()
                            if(!continuation.isCancelled) continuation.resume(bytes)
                        } catch(e:Exception) { if(!continuation.isCancelled) continuation.resumeWithException(e) }
                    }
                }
            })
        }
    }
    override fun close() { client.dispatcher.cancelAll();client.connectionPool.evictAll();client.dispatcher.executorService.shutdown() }
}

/** TLS socket creation and disposal can do I/O; never perform either on Android's main thread. */
suspend fun <T> withRobotConnection(pairing:RobotPairing,action:suspend (RobotConnection)->T):T {
    val connection=withContext(NonCancellable+Dispatchers.IO) { RobotConnection(pairing) }
    try { return action(connection) }
    finally { withContext(NonCancellable+Dispatchers.IO) { connection.close() } }
}
