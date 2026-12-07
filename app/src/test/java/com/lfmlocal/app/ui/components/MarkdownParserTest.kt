package com.lfmlocal.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun `parseThoughtAndContent extracts closed think block and answer`() {
        val res = parseThoughtAndContent("<think>step 1\nstep 2</think>\nFinal reply")
        assertEquals("step 1\nstep 2", res.thought)
        assertEquals("Final reply", res.answer)
        assertFalse(res.isThinkingActive)
    }

    @Test
    fun `parseThoughtAndContent handles live unclosed think stream`() {
        val res = parseThoughtAndContent("<thought>pondering...")
        assertEquals("pondering...", res.thought)
        assertEquals("", res.answer)
        assertTrue(res.isThinkingActive)
    }

    @Test
    fun `parseThoughtAndContent handles prefilled open tag with only close tag`() {
        val res = parseThoughtAndContent("2+2 is 4</think>The answer is 4.")
        assertEquals("2+2 is 4", res.thought)
        assertEquals("The answer is 4.", res.answer)
        assertFalse(res.isThinkingActive)
    }

    @Test
    fun `parseThoughtAndContent returns raw answer when no tags exist`() {
        val res = parseThoughtAndContent("Plain answer")
        assertNull(res.thought)
        assertEquals("Plain answer", res.answer)
        assertFalse(res.isThinkingActive)
    }

    @Test
    fun `parseMessageContent splits prose code table and mermaid segments`() {
        val raw = """
            Intro text
            ```kotlin
            fun hi() = 1
            ```
            | Name | Score |
            | --- | --- |
            | FireLM | 100 |
            ```mermaid
            graph TD
            A-->B
            ```
        """.trimIndent()

        val segments = parseMessageContent(raw)
        assertEquals(4, segments.size)
        assertTrue(segments[0] is ContentSegment.Text)
        assertTrue(segments[1] is ContentSegment.Code)
        assertEquals("KOTLIN", (segments[1] as ContentSegment.Code).language)
        assertTrue(segments[2] is ContentSegment.Table)
        val table = segments[2] as ContentSegment.Table
        assertEquals(listOf("Name", "Score"), table.headers)
        assertEquals(listOf(listOf("FireLM", "100")), table.rows)
        assertTrue(segments[3] is ContentSegment.Mermaid)
    }
}
