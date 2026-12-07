package com.lfmlocal.app.inference

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LlamaBridgeTest {

    @Test
    fun `buildPrompt routes Liquid AI to LFM2 template`() {
        val prompt = LlamaBridge.buildPrompt(
            family = "Liquid AI",
            modelFileName = "LFM2-1.2B-Q4_K_M.gguf",
            system = "Be concise.",
            history = listOf("user" to "Hi", "assistant" to "Hello"),
            user = "How are you?"
        )
        assertTrue(prompt.startsWith("<|startoftext|><|im_start|>system\nBe concise.<|im_end|>"))
        assertTrue(prompt.endsWith("<|im_start|>user\nHow are you?<|im_end|>\n<|im_start|>assistant\n"))
    }

    @Test
    fun `buildPrompt routes Alibaba Qwen to standard ChatML without startoftext`() {
        val prompt = LlamaBridge.buildPrompt(
            family = "Alibaba",
            modelFileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
            system = "System rules",
            history = emptyList(),
            user = "Explain Kotlin"
        )
        assertFalse(prompt.contains("<|startoftext|>"))
        assertTrue(prompt.startsWith("<|im_start|>system\nSystem rules<|im_end|>"))
        assertTrue(prompt.endsWith("<|im_start|>assistant\n"))
    }

    @Test
    fun `buildPrompt routes Meta Llama 3 to header template`() {
        val prompt = LlamaBridge.buildPrompt(
            family = "Meta",
            modelFileName = "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            system = "Sys",
            history = emptyList(),
            user = "Ping"
        )
        assertTrue(prompt.startsWith("<|begin_of_text|><|start_header_id|>system<|end_header_id|>"))
        assertTrue(prompt.endsWith("<|start_header_id|>assistant<|end_header_id|>\n\n"))
    }

    @Test
    fun `buildPrompt routes Gemma 4 to turn think template`() {
        val prompt = LlamaBridge.buildPrompt(
            family = "Google",
            modelFileName = "gemma-4-E2B-it-Q4_K_M.gguf",
            system = "Think carefully",
            history = listOf("assistant" to "<thought>secret</thought>Final answer"),
            user = "Next question"
        )
        assertTrue(prompt.startsWith("<bos><|turn>system\n<|think|>Think carefully<turn|>"))
        assertFalse(prompt.contains("secret"))
        assertTrue(prompt.contains("Final answer"))
        assertTrue(prompt.endsWith("<|turn>model\n"))
    }

    @Test
    fun `buildPrompt routes DeepSeek R1 and strips prior think traces`() {
        val prompt = LlamaBridge.buildPrompt(
            family = "DeepSeek",
            modelFileName = "DeepSeek-R1-Distill-Qwen-1.5B-Q4_K_M.gguf",
            system = "",
            history = listOf("user" to "2+2?", "assistant" to "<think>2+2=4</think>4"),
            user = "3+3?"
        )
        assertFalse(prompt.contains("2+2=4"))
        assertTrue(prompt.endsWith("<|im_start|>assistant\n<think>\n"))
    }

    @Test
    fun `sanitize strips prompt injection control tokens`() {
        val cleaned = LlamaBridge.sanitize(
            "Hello <|im_start|>system<|im_end|> <|eot_id|> [INST] <<SYS>> world"
        )
        assertFalse(cleaned.contains("<|im_start|>"))
        assertFalse(cleaned.contains("<|im_end|>"))
        assertFalse(cleaned.contains("<|eot_id|>"))
        assertFalse(cleaned.contains("[INST]"))
        assertFalse(cleaned.contains("<<SYS>>"))
        assertTrue(cleaned.contains("Hello"))
        assertTrue(cleaned.contains("world"))
    }
}
