package com.lfmlocal.core

import com.lfmlocal.core.model.ModelCatalog
import com.lfmlocal.core.storage.GgufScanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GgufAndStorageTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `isValidGguf accepts valid GGUF magic header and rejects truncated or HTML files`() {
        val valid = tempFolder.newFile("model.gguf")
        valid.writeBytes(byteArrayOf(0x47, 0x47, 0x55, 0x46) + ByteArray(32))
        assertTrue(GgufScanner.isValidGguf(valid))

        val tooSmall = tempFolder.newFile("tiny.gguf")
        tooSmall.writeBytes(byteArrayOf(0x47, 0x47, 0x55, 0x46))
        assertFalse(GgufScanner.isValidGguf(tooSmall))

        val htmlError = tempFolder.newFile("error.gguf")
        htmlError.writeText("<html><body>404 Not Found</body></html>")
        assertFalse(GgufScanner.isValidGguf(htmlError))

        val missing = File(tempFolder.root, "does-not-exist.gguf")
        assertFalse(GgufScanner.isValidGguf(missing))
    }

    @Test
    fun `createCustomModel detects thinking models and metadata`() {
        val r1File = tempFolder.newFile("my-deepseek-r1-q4.gguf")
        r1File.writeBytes(ByteArray(2 * 1024 * 1024))
        val model = ModelCatalog.createCustomModel(r1File)

        assertTrue(model.isCustom)
        assertTrue(model.supportsThinking)
        assertEquals("my-deepseek-r1-q4", model.label)
        assertEquals(2, model.sizeMb)
        assertEquals(2L * 1024L * 1024L, model.exactBytes)
    }

    @Test
    fun `ModelCatalog byId falls back to recommended model on unknown id`() {
        val fallback = ModelCatalog.byId("nonexistent-model-id")
        assertTrue(fallback.recommended)
    }
}
