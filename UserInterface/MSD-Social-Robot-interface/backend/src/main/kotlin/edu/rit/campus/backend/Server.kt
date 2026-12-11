package edu.rit.campus.backend

import com.sun.net.httpserver.HttpServer
import com.sun.net.httpserver.HttpExchange
import edu.rit.campus.core.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.InetSocketAddress
import java.util.concurrent.Executors

/** Development-only API. Loopback by default; never a robot-control or public production server. */
class DemoServer(host: String = "127.0.0.1", port: Int = 8080) : AutoCloseable {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val workers = Executors.newFixedThreadPool(4)
    private val server = HttpServer.create(InetSocketAddress(host, port), 16).apply { executor = workers }
    val port: Int get() = server.address.port
    init {
        server.createContext("/") { exchange ->
            try {
                val path = exchange.requestURI.path
                when {
                    exchange.requestMethod == "GET" && path == "/health" -> exchange.send(200, json.encodeToString(Health()))
                    exchange.requestMethod == "GET" && path == "/v1/catalog" -> exchange.send(200, json.encodeToString(DemoCatalog.value))
                    exchange.requestMethod == "GET" && path == "/v1/robot/status" -> exchange.send(200, json.encodeToString(RobotStatus()))
                    exchange.requestMethod == "POST" && path == "/v1/assistant/query" -> {
                        if (exchange.requestHeaders.getFirst("Content-Type")?.substringBefore(';')?.trim() != "application/json") {
                            exchange.send(415, json.encodeToString(ApiError("content_type", "Use application/json")))
                        } else {
                            val bytes = exchange.requestBody.readNBytes(4097)
                            if (bytes.size > 4096) exchange.send(413, json.encodeToString(ApiError("too_large", "Request exceeds 4096 bytes")))
                            else {
                                val request = json.decodeFromString<AssistantRequest>(bytes.toString(Charsets.UTF_8))
                                val reply = runBlocking { DemoAssistant(0).ask(request.message) }
                                exchange.send(200, json.encodeToString(reply))
                            }
                        }
                    }
                    path in setOf("/health", "/v1/catalog", "/v1/robot/status", "/v1/assistant/query") -> exchange.send(405, json.encodeToString(ApiError("method", "Method not allowed")))
                    else -> exchange.send(404, json.encodeToString(ApiError("not_found", "No such demo endpoint")))
                }
            } catch (_: IllegalArgumentException) {
                exchange.send(400, json.encodeToString(ApiError("invalid_request", "Send a valid JSON question with 1–500 characters")))
            } catch (_: Exception) {
                runCatching { exchange.send(500, json.encodeToString(ApiError("internal", "Demo request failed"))) }
            } finally { exchange.close() }
        }
    }
    fun start(): DemoServer { server.start(); return this }
    override fun close() { server.stop(0); workers.shutdownNow() }
}
private fun HttpExchange.send(status: Int, body: String) {
    responseHeaders.set("Content-Type", "application/json; charset=utf-8")
    responseHeaders.set("Cache-Control", "no-store")
    responseHeaders.set("X-Content-Type-Options", "nosniff")
    val bytes = body.toByteArray(Charsets.UTF_8)
    sendResponseHeaders(status, bytes.size.toLong())
    responseBody.use { it.write(bytes) }
}
fun main() {
    val host = System.getenv("DEMO_HOST") ?: "127.0.0.1"
    val port = System.getenv("DEMO_PORT")?.toIntOrNull() ?: 8080
    val server = DemoServer(host, port).start()
    Runtime.getRuntime().addShutdownHook(Thread { server.close() })
    println("RIT demo API: http://$host:${server.port} (sample data only; no robot control)")
}
