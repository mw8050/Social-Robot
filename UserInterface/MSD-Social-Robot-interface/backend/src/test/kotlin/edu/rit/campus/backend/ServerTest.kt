package edu.rit.campus.backend

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import kotlin.test.*

class ServerTest {
    private val client = HttpClient.newHttpClient()
    private fun request(server: DemoServer, path: String, body: String? = null, contentType: String = "application/json"): HttpResponse<String> {
        val builder = HttpRequest.newBuilder(URI("http://127.0.0.1:${server.port}$path"))
        if(body != null) builder.header("Content-Type", contentType).POST(HttpRequest.BodyPublishers.ofString(body))
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString())
    }
    @Test fun serverReturnsCatalogAndScriptedAnswers() {
        DemoServer(port = 0).start().use { server ->
            assertEquals(200, request(server, "/health").statusCode())
            assertTrue(request(server, "/v1/catalog").body().contains("Wallace Library"))
            val answer = request(server, "/v1/assistant/query", """{"message":"Where is the library?"}""")
            assertEquals(200, answer.statusCode())
            assertTrue(answer.body().contains("wallace"))
            assertTrue(answer.body().contains("\"isDemo\":true"))
        }
    }
    @Test fun invalidInputAndRobotCommandsAreRejected() {
        DemoServer(port = 0).start().use { server ->
            assertEquals(400, request(server, "/v1/assistant/query", "bad json").statusCode())
            assertEquals(400, request(server, "/v1/assistant/query", """{"message":""}""").statusCode())
            assertEquals(413, request(server, "/v1/assistant/query", "x".repeat(4097)).statusCode())
            assertEquals(415, request(server, "/v1/assistant/query", "{}", "text/plain").statusCode())
            assertEquals(405, request(server, "/v1/catalog", "{}").statusCode())
            assertEquals(404, request(server, "/v1/navigation", "{}").statusCode())
        }
    }
}
