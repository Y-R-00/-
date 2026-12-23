package com.example.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class WebSearchHit(
    val title: String,
    val snippet: String,
    val url: String
)

data class PipelineResult(
    val processedPrompt: String,
    val appliedSteps: List<String>,
    val routedModelOverride: String? = null
)

object PipelineEngine {
    private val EMAIL_REGEX = Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}")
    private val PHONE_REGEX = Regex("\\+?\\d[\\d\\s\\-()]{8,}\\d")

    fun runPreProcess(
        prompt: String,
        pipesEnabled: Boolean,
        filtersEnabled: Boolean,
        maskSensitiveData: Boolean = true
    ): PipelineResult {
        var text = prompt
        val steps = mutableListOf<String>()
        var routed: String? = null
        if (filtersEnabled && maskSensitiveData) {
            val maskedEmails = EMAIL_REGEX.replace(text, "[REDACTED_EMAIL]")
            val masked = PHONE_REGEX.replace(maskedEmails, "[REDACTED_PHONE]")
            if (masked != text) {
                text = masked
                steps.add("PII Filter")
            }
        }
        if (pipesEnabled) {
            if (text.length > 4000) steps.add("Long-Context Pipe")
            if (text.startsWith("/fast ", ignoreCase = true)) {
                text = text.removePrefix("/fast ").trim()
                routed = "gemini-3.5-flash-lite"
                steps.add("Smart Router → Flash-Lite")
            }
        }
        return PipelineResult(text, steps, routed)
    }

    fun runPostProcess(response: String, filtersEnabled: Boolean): String {
        if (!filtersEnabled) return response
        return response.trim()
    }
}

class WebSearchAndWebhookClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun searchWeb(
        query: String,
        engine: String,
        endpoint: String,
        apiKey: String,
        resultCount: Int
    ): Result<List<WebSearchHit>> = withContext(Dispatchers.IO) {
        try {
            val q = URLEncoder.encode(query.trim(), "UTF-8")
            val limit = resultCount.coerceIn(1, 10)
            val hits = when (engine.lowercase()) {
                "searxng" -> {
                    if (endpoint.isBlank()) return@withContext Result.failure(IllegalArgumentException("SearXNG endpoint required"))
                    val url = "${endpoint.trimEnd('/')}/search?q=$q&format=json"
                    val req = Request.Builder().url(url).get().build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) throw IllegalStateException("SearXNG HTTP ${resp.code}")
                        val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("results") ?: JSONArray()
                        (0 until arr.length()).take(limit).mapNotNull { i ->
                            val o = arr.optJSONObject(i) ?: return@mapNotNull null
                            WebSearchHit(o.optString("title"), o.optString("content"), o.optString("url"))
                        }
                    }
                }
                "brave search", "brave" -> {
                    if (apiKey.isBlank()) return@withContext Result.failure(IllegalArgumentException("Brave API key required"))
                    val req = Request.Builder()
                        .url("https://api.search.brave.com/res/v1/web/search?q=$q&count=$limit")
                        .addHeader("X-Subscription-Token", apiKey)
                        .addHeader("Accept", "application/json")
                        .get().build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) throw IllegalStateException("Brave HTTP ${resp.code}")
                        val arr = JSONObject(resp.body?.string().orEmpty())
                            .optJSONObject("web")?.optJSONArray("results") ?: JSONArray()
                        (0 until arr.length()).take(limit).mapNotNull { i ->
                            val o = arr.optJSONObject(i) ?: return@mapNotNull null
                            WebSearchHit(o.optString("title"), o.optString("description"), o.optString("url"))
                        }
                    }
                }
                "tavily" -> {
                    if (apiKey.isBlank()) return@withContext Result.failure(IllegalArgumentException("Tavily API key required"))
                    val body = JSONObject().put("api_key", apiKey).put("query", query).put("max_results", limit).toString()
                    val req = Request.Builder().url("https://api.tavily.com/search").post(body.toRequestBody(jsonMedia)).build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) throw IllegalStateException("Tavily HTTP ${resp.code}")
                        val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("results") ?: JSONArray()
                        (0 until arr.length()).take(limit).mapNotNull { i ->
                            val o = arr.optJSONObject(i) ?: return@mapNotNull null
                            WebSearchHit(o.optString("title"), o.optString("content"), o.optString("url"))
                        }
                    }
                }
                else -> {
                    // DuckDuckGo Instant Answer API (zero-key default!)
                    val req = Request.Builder()
                        .url("https://api.duckduckgo.com/?q=$q&format=json&no_redirect=1&no_html=1")
                        .get().build()
                    client.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) throw IllegalStateException("DuckDuckGo HTTP ${resp.code}")
                        val root = JSONObject(resp.body?.string().orEmpty())
                        val out = mutableListOf<WebSearchHit>()
                        val abs = root.optString("AbstractText")
                        if (abs.isNotBlank()) {
                            out.add(WebSearchHit(root.optString("Heading", query), abs, root.optString("AbstractURL")))
                        }
                        val related = root.optJSONArray("RelatedTopics") ?: JSONArray()
                        for (i in 0 until related.length()) {
                            if (out.size >= limit) break
                            val o = related.optJSONObject(i) ?: continue
                            val txt = o.optString("Text")
                            val firstUrl = o.optString("FirstURL")
                            if (txt.isNotBlank()) out.add(WebSearchHit(txt.take(60), txt, firstUrl))
                        }
                        out
                    }
                }
            }
            Result.success(hits)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendWebhook(url: String, eventName: String, message: String): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val clean = url.trim()
                if (!clean.startsWith("http")) {
                    return@withContext Result.failure(IllegalArgumentException("Enter a valid HTTPS webhook URL."))
                }
                val textPayload = "[Glock Yousivar • $eventName] $message"
                val json = if (clean.contains("discord")) {
                    JSONObject().put("content", textPayload)
                } else {
                    JSONObject().put("text", textPayload).put("event", eventName)
                }
                val req = Request.Builder().url(clean).post(json.toString().toRequestBody(jsonMedia)).build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext Result.failure(IllegalStateException("Webhook HTTP ${resp.code}"))
                    Result.success("Delivered (${resp.code})")
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
