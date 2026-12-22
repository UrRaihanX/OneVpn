package com.urraihanx.onevpn.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files

class IoSafetyTest {

    @Test fun writeAtomicTextReplacesFileCleanlyWithoutLeavingTempFiles() {
        val dir = Files.createTempDirectory("onevpn-atomic-test").toFile()
        try {
            val target = File(dir, "state.json")
            IoSafety.writeAtomicText(target, "first")
            assertEquals("first", target.readText())
            IoSafety.writeAtomicText(target, "second-version")
            assertEquals("second-version", target.readText())
            assertEquals(listOf("state.json"), dir.list()?.toList())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun readStreamBoundedReadsWithinLimit() {
        val text = "hello-onevpn"
        val read = IoSafety.readStreamBounded(ByteArrayInputStream(text.toByteArray()), 64)
        assertEquals(text, read)
    }

    @Test(expected = IOException::class)
    fun readStreamBoundedRejectsOversizedPayload() {
        val oversized = ByteArray(128) { 'A'.code.toByte() }
        IoSafety.readStreamBounded(ByteArrayInputStream(oversized), 64)
    }
}
