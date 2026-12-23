package com.example.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class ExternalProvidersClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val roundRobinIndex = AtomicInteger(0)

    private fun pickOllamaEndpoints(urls: List<String>, loadBalance: Boolean): List<String> {
        val clean = urls.map { it.trim().trimEnd('/') }.filter { it.startsWith("http") }
        if (clean.isEmpty()) return emptyList()
        if (!loadBalance || clean.size == 1) return clean
        val start = Math.floorMod(roundRobinIndex.getAndIncrement(), clean.size)
        return (clean.indices).map { i -> clean[(start + i) % clean.size] }
    }

    suspend fun listOllamaModels(urls: List<String>, loadBalance: Boolean): Result<List<String>> =
        withContext(Dispatchers.IO) {
            val ordered = pickOllamaEndpoints(urls, loadBalance)
            if (ordered.isEmpty()) return@withContext Result.failure(IllegalArgumentException("No Ollama URL configured."))
            var lastErr: Exception? = null
            for (base in ordered) {
                try {
                    val req = Request.Builder().url("$base/api/tags").get().build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) throw IllegalStateException("Ollama HTTP ${resp.code}")
                        val body = resp.body?.string().orEmpty()
                        val json = JSONObject(body)
                        val arr = json.optJSONArray("models") ?: JSONArray()
                        val names = (0 until arr.length()).mapNotNull { i ->
                            arr.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }
                        }
                        return@withContext Result.success(names)
                    }
                } catch (e: Exception) {
                    lastErr = e
                }
            }
            Result.failure(lastErr ?: IllegalStateException("Unable to reach Ollama servers."))
        }

    suspend fun pullOllamaModel(baseUrl: String, modelName: String): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val clean = baseUrl.trim().trimEnd('/')
                val payload = JSONObject().put("name", modelName.trim()).put("stream", false).toString()
                val req = Request.Builder().url("$clean/api/pull").post(payload.toRequestBody(jsonMedia)).build()
                client.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Pull HTTP ${resp.code}: $body"))
                    Result.success("Pull completed: ${modelName.trim()}")
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun deleteOllamaModel(baseUrl: String, modelName: String): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val clean = baseUrl.trim().trimEnd('/')
                val payload = JSONObject().put("name", modelName.trim()).toString()
                val req = Request.Builder().url("$clean/api/delete").delete(payload.toRequestBody(jsonMedia)).build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Delete HTTP ${resp.code}"))
                    Result.success("Deleted model: ${modelName.trim()}")
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    fun streamOllamaChat(
        urls: List<String>,
        loadBalance: Boolean,
        modelName: String,
        history: List<ChatTurn>,
        prompt: String,
        systemPrompt: String,
        temperature: Double
    ): Flow<String> = flow {
        val ordered = pickOllamaEndpoints(urls, loadBalance)
        if (ordered.isEmpty()) throw IllegalStateException("No Ollama server URL configured in Admin → Models.")
        val targetModel = modelName.removePrefix("ollama:").ifBlank { "llama3.2" }

        val messagesArr = JSONArray().apply {
            if (systemPrompt.isNotBlank()) {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
            }
            history.takeLast(14).forEach {
                put(JSONObject().put("role", if (it.role == "assistant") "assistant" else "user").put("content", it.text))
            }
            put(JSONObject().put("role", "user").put("content", prompt))
        }
        val payload = JSONObject()
            .put("model", targetModel)
            .put("messages", messagesArr)
            .put("stream", true)
            .put("options", JSONObject().put("temperature", temperature))
            .toString()

        var lastError: Exception? = null
        for (base in ordered) {
            try {
                val req = Request.Builder()
                    .url("$base/api/chat")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("Ollama ($base) HTTP ${resp.code}")
                    val stream = resp.body?.byteStream() ?: throw IllegalStateException("Ollama ($base) returned empty body")
                    val reader = BufferedReader(InputStreamReader(stream))
                    while (true) {
                        val line = reader.readLine() ?: break
                        val trimmed = line.trim()
                        if (trimmed.isEmpty()) continue
                        val obj = JSONObject(trimmed)
                        val chunk = obj.optJSONObject("message")?.optString("content").orEmpty()
                        if (chunk.isNotEmpty()) emit(chunk)
                        if (obj.optBoolean("done", false)) return@flow
                    }
                }
                return@flow
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("All Ollama endpoints failed.")
    }.flowOn(Dispatchers.IO)

    fun streamOpenAiCompatible(
        baseUrl: String,
        apiKey: String,
        modelName: String,
        history: List<ChatTurn>,
        prompt: String,
        systemPrompt: String,
        temperature: Double,
        maxTokens: Int
    ): Flow<String> = flow {
        val cleanBase = baseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank()) throw IllegalStateException("OpenAI-compatible Base URL is not configured.")
        if (apiKey.isBlank() && !cleanBase.contains("localhost") && !cleanBase.contains("10.0.2.2") && !cleanBase.contains("127.0.0.1")) {
            throw IllegalStateException("API key is required for $cleanBase. Configure it in Admin → Models.")
        }

        val messagesArr = JSONArray().apply {
            if (systemPrompt.isNotBlank()) {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
            }
            history.takeLast(14).forEach {
                put(JSONObject().put("role", if (it.role == "assistant") "assistant" else "user").put("content", it.text))
            }
            put(JSONObject().put("role", "user").put("content", prompt))
        }
        val payload = JSONObject()
            .put("model", modelName.ifBlank { "gpt-4o-mini" })
            .put("messages", messagesArr)
            .put("stream", true)
            .put("temperature", temperature.coerceIn(0.0, 2.0))
            .put("max_tokens", maxTokens.coerceIn(64, 16384))
            .toString()

        val reqBuilder = Request.Builder()
            .url("$cleanBase/chat/completions")
            .post(payload.toRequestBody(jsonMedia))
        if (apiKey.isNotBlank()) {
            reqBuilder.addHeader("Authorization", "Bearer $apiKey")
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string().orEmpty().take(240)
                throw IllegalStateException("Provider HTTP ${resp.code}: $errBody")
            }
            val stream = resp.body?.byteStream() ?: throw IllegalStateException("Provider returned empty body")
            val reader = BufferedReader(InputStreamReader(stream))
            while (true) {
                val line = reader.readLine() ?: break
                val trimmed = line.trim()
                if (!trimmed.startsWith("data:")) continue
                val data = trimmed.removePrefix("data:").trim()
                if (data == "[DONE]") return@flow
                val obj = runCatching { JSONObject(data) }.getOrNull() ?: continue
                val delta = obj.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("delta")
                    ?.optString("content")
                    .orEmpty()
                if (delta.isNotEmpty()) emit(delta)
            }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun testOpenAiEndpoint(baseUrl: String, apiKey: String): Result<Int> =
        withContext(Dispatchers.IO) {
            try {
                val cleanBase = baseUrl.trim().trimEnd('/')
                val reqBuilder = Request.Builder().url("$cleanBase/models").get()
                if (apiKey.isNotBlank()) reqBuilder.addHeader("Authorization", "Bearer $apiKey")
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}"))
                    val json = JSONObject(resp.body?.string().orEmpty())
                    val count = json.optJSONArray("data")?.length() ?: 0
                    Result.success(count)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
