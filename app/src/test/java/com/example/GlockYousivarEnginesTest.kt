package com.example

import com.example.ai.ChatTurn
import com.example.ai.OnDeviceAiManager
import com.example.ai.PipelineEngine
import com.example.ai.RagEngine
import com.example.data.local.RagChunkEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlockYousivarEnginesTest {

    @Test
    fun ragChunking_respectsSizeAndOverlap() {
        val sample = (1..80).joinToString(" ") { "word$it" }
        val chunks = RagEngine.chunkText(sample, chunkSize = 120, chunkOverlap = 24)
        assertTrue(chunks.size >= 3)
        chunks.forEach { assertTrue(it.isNotBlank()) }
    }

    @Test
    fun ragHybridRanking_prioritizesRelevantChunk() {
        val target = RagChunkEntity(
            chunkId = 1, kbId = "kb1", documentName = "arch.md", chunkIndex = 0,
            content = "Glock Yousivar uses llama.cpp with Qwen2.5-1.5B-Instruct and use_mmap = true.",
            tokenCount = 10, vectorJson = RagEngine.computeEmbeddingJson("Glock Yousivar uses llama.cpp with Qwen2.5-1.5B-Instruct and use_mmap = true."),
            createdAtMs = 1L
        )
        val unrelated = RagChunkEntity(
            chunkId = 2, kbId = "kb1", documentName = "food.txt", chunkIndex = 1,
            content = "Baking blueberry muffins requires flour, sugar, and eggs.",
            tokenCount = 8, vectorJson = RagEngine.computeEmbeddingJson("Baking blueberry muffins requires flour, sugar, and eggs."),
            createdAtMs = 2L
        )
        val ranked = RagEngine.rankChunks("llama.cpp Qwen2.5 use_mmap", listOf(unrelated, target), hybridSearch = true, rerankerEnabled = true, topK = 2, minConfidence = 0.05)
        assertTrue(ranked.isNotEmpty())
        assertEquals("arch.md", ranked.first().chunk.documentName)
    }

    @Test
    fun pipelineFilter_masksEmailsAndRoutesFastPrefix() {
        val res = PipelineEngine.runPreProcess(
            prompt = "/fast Contact user@example.com for details",
            pipesEnabled = true,
            filtersEnabled = true
        )
        assertFalse(res.processedPrompt.contains("user@example.com"))
        assertTrue(res.processedPrompt.contains("[REDACTED_EMAIL]"))
        assertEquals("gemini-3.5-flash-lite", res.routedModelOverride)
    }

    @Test
    fun qwenChatMlPrompt_formatsRolesProperly() {
        val formatted = OnDeviceAiManager.formatQwenChatMlPrompt(
            systemPrompt = "System rules",
            history = listOf(ChatTurn("user", "Hi"), ChatTurn("assistant", "Hello")),
            userPrompt = "Explain RAG"
        )
        assertTrue(formatted.contains("<|im_start|>system"))
        assertTrue(formatted.contains("<|im_start|>user\nExplain RAG<|im_end|>"))
        assertTrue(formatted.endsWith("<|im_start|>assistant\n"))
    }
}
