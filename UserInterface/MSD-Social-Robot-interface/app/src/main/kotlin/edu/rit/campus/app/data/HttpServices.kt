package edu.rit.campus.app.data

import edu.rit.campus.core.*
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Optional adapter for the proposed demo API. Not activated by the offline demo UI. */
class HttpServices(baseUrl: String, private val client: OkHttpClient = OkHttpClient.Builder()
    .callTimeout(8, TimeUnit.SECONDS).connectTimeout(4, TimeUnit.SECONDS).build()) : CampusRepository, AssistantService {
    private val base = baseUrl.toHttpUrl().also { require(it.isHttps) { "A trusted HTTPS endpoint is required" } }
    private val json = Json { ignoreUnknownKeys = true }
    override suspend fun loadCatalog(): CampusCatalog {
        val catalog = json.decodeFromString<CampusCatalog>(execute(Request.Builder().url(base.resolve("/v1/catalog")!!).build()))
        require(catalog.schemaVersion == 1) { "Unsupported catalog schema" }
        return catalog
    }
    override suspend fun ask(message: String): AssistantReply {
        require(message.isNotBlank() && message.length <= 500)
        return json.decodeFromString(execute(Request.Builder().url(base.resolve("/v1/assistant/query")!!)
            .post(json.encodeToString(AssistantRequest(message)).toRequestBody("application/json".toMediaType())).build()))
    }
    private suspend fun execute(request: Request): String = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (!continuation.isCancelled) continuation.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) {
                response.use {
                    if (continuation.isCancelled) return
                    try {
                        if (!it.isSuccessful) throw IOException("Service returned ${it.code}")
                        val body = it.body ?: throw IOException("Empty response")
                        val source = body.source()
                        source.request(1_048_577)
                        if (source.buffer.size > 1_048_576) throw IOException("Response too large")
                        continuation.resume(source.readUtf8())
                    } catch (e: Exception) { if (!continuation.isCancelled) continuation.resumeWithException(e) }
                }
            }
        })
    }
}
