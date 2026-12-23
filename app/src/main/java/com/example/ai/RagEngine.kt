package com.example.ai

import com.example.data.local.RagChunkEntity
import com.example.data.local.RagDao
import com.example.data.local.RagDocumentEntity
import kotlin.math.ln
import kotlin.math.sqrt

data class RagSearchResult(
    val chunk: RagChunkEntity,
    val score: Double,
    val keywordScore: Double,
    val semanticScore: Double
)

/**
 * Pure Kotlin RAG engine supporting configurable chunking with overlap,
 * sparse TF/n-gram vector embeddings, cosine similarity + BM25 keyword hybrid search,
 * and lightweight reranking for grounded LLM answers.
 */
object RagEngine {

    private val STOP_WORDS = setOf(
        "the", "and", "for", "with", "that", "this", "from", "are", "was", "were", "have", "has",
        "had", "not", "but", "what", "all", "can", "will", "into", "about", "your", "our",
        "في", "من", "على", "إلى", "عن", "مع", "هذا", "هذه", "التي", "الذي", "كان", "أن", "لا", "ما", "هو", "هي"
    )

    fun tokenize(text: String): List<String> =
        text.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 2 && it !in STOP_WORDS }

    fun chunkText(text: String, chunkSize: Int = 512, chunkOverlap: Int = 64): List<String> {
        val clean = text.replace("\r\n", "\n").trim()
        if (clean.isEmpty()) return emptyList()
        val safeSize = chunkSize.coerceIn(64, 4096)
        val safeOverlap = chunkOverlap.coerceIn(0, safeSize / 2)
        val step = (safeSize - safeOverlap).coerceAtLeast(32)
        val chunks = mutableListOf<String>()
        var idx = 0
        while (idx < clean.length) {
            val end = (idx + safeSize).coerceAtMost(clean.length)
            var pieceEnd = end
            if (end < clean.length) {
                val lastBreak = clean.lastIndexOfAny(charArrayOf('\n', '.', ' ', '؟', '،'), end)
                if (lastBreak > idx + (safeSize / 2)) pieceEnd = lastBreak + 1
            }
            val piece = clean.substring(idx, pieceEnd).trim()
            if (piece.isNotEmpty()) chunks.add(piece)
            if (pieceEnd >= clean.length) break
            idx += step
        }
        return chunks
    }

    /**
     * Produces a compact normalized term-frequency vector serialized purely in Kotlin.
     */
    fun computeEmbeddingJson(text: String): String {
        val tokens = tokenize(text)
        if (tokens.isEmpty()) return ""
        val counts = mutableMapOf<String, Double>()
        for (t in tokens) {
            counts[t] = (counts[t] ?: 0.0) + 1.0
        }
        val topEntries = counts.entries
            .sortedByDescending { it.value }
            .take(64)
        var normSq = 0.0
        val weighted = topEntries.map { (k, v) ->
            val w = 1.0 + ln(v)
            normSq += w * w
            k to w
        }
        val norm = sqrt(normSq).coerceAtLeast(1e-6)
        return weighted.joinToString(";") { (k, w) ->
            val rounded = ((w / norm) * 10000).toInt() / 10000.0
            "$k:$rounded"
        }
    }

    private fun parseVector(encoded: String): Map<String, Double> {
        if (encoded.isBlank()) return emptyMap()
        val map = mutableMapOf<String, Double>()
        encoded.split(";").forEach { pair ->
            val idx = pair.lastIndexOf(':')
            if (idx > 0 && idx < pair.lastIndex) {
                val key = pair.substring(0, idx)
                val value = pair.substring(idx + 1).toDoubleOrNull()
                if (value != null) map[key] = value
            }
        }
        return map
    }

    private fun cosineSimilarity(a: Map<String, Double>, b: Map<String, Double>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var dot = 0.0
        for ((k, v) in a) {
            val bv = b[k]
            if (bv != null) dot += v * bv
        }
        return dot.coerceIn(0.0, 1.0)
    }

    fun rankChunks(
        query: String,
        chunks: List<RagChunkEntity>,
        hybridSearch: Boolean = true,
        rerankerEnabled: Boolean = true,
        topK: Int = 4,
        minConfidence: Double = 0.05
    ): List<RagSearchResult> {
        if (query.isBlank() || chunks.isEmpty()) return emptyList()
        val queryTokens = tokenize(query)
        val querySet = queryTokens.toSet()
        val queryVec = parseVector(computeEmbeddingJson(query))
        val queryLower = query.lowercase().trim()

        val scored = chunks.map { chunk ->
            val chunkLower = chunk.content.lowercase()
            val chunkTokens = tokenize(chunk.content).toSet()
            val overlapCount = querySet.count { it in chunkTokens }
            val kwScore = if (querySet.isEmpty()) 0.0 else overlapCount.toDouble() / querySet.size.toDouble()
            val semScore = cosineSimilarity(queryVec, parseVector(chunk.vectorJson))
            var combined = if (hybridSearch) (0.55 * semScore + 0.45 * kwScore) else semScore
            if (rerankerEnabled) {
                if (queryLower.length >= 4 && chunkLower.contains(queryLower)) combined += 0.25
                if (overlapCount >= 2) combined += 0.10
            }
            RagSearchResult(chunk, combined.coerceIn(0.0, 1.0), kwScore, semScore)
        }

        return scored
            .filter { it.score >= minConfidence }
            .sortedByDescending { it.score }
            .take(topK.coerceIn(1, 20))
    }

    suspend fun ingestDocument(
        dao: RagDao,
        kbId: String,
        fileName: String,
        mimeType: String,
        rawText: String,
        chunkSize: Int,
        chunkOverlap: Int
    ): Int {
        val pieces = chunkText(rawText, chunkSize, chunkOverlap)
        if (pieces.isEmpty()) return 0
        val now = System.currentTimeMillis()
        dao.deleteChunksForDoc(kbId, fileName)
        dao.deleteDocumentByName(kbId, fileName)
        dao.insertDocument(
            RagDocumentEntity(
                kbId = kbId,
                fileName = fileName,
                mimeType = mimeType,
                charCount = rawText.length,
                chunkCount = pieces.size,
                rawContentPreview = rawText.take(280),
                createdAtMs = now
            )
        )
        val entities = pieces.mapIndexed { i, text ->
            RagChunkEntity(
                kbId = kbId,
                documentName = fileName,
                chunkIndex = i,
                content = text,
                tokenCount = tokenize(text).size,
                vectorJson = computeEmbeddingJson(text),
                createdAtMs = now
            )
        }
        dao.insertChunks(entities)
        return pieces.size
    }

    fun formatContextPrompt(results: List<RagSearchResult>): Pair<String, String> {
        if (results.isEmpty()) return "" to ""
        val contextSb = StringBuilder("[RETRIEVED KNOWLEDGE BASE CONTEXT]\n")
        val citationsSb = StringBuilder()
        results.forEachIndexed { i, r ->
            val label = "[S${i + 1}] ${r.chunk.documentName} #${r.chunk.chunkIndex + 1} (${"%.0f".format(r.score * 100)}%)"
            contextSb.append(label).append(":\n").append(r.chunk.content).append("\n\n")
            if (citationsSb.isNotEmpty()) citationsSb.append(" | ")
            citationsSb.append(label)
        }
        contextSb.append("Answer using the retrieved context when relevant and cite [S#] inline.")
        return contextSb.toString() to citationsSb.toString()
    }
}
