package com.urraihanx.onevpn.data

import okhttp3.ResponseBody
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream

/** Shared storage and HTTP payload safety helpers. */
object IoSafety {

    /**
     * Writes [content] to a sibling temporary file, flushes/syncs it, and atomically replaces [target].
     * Leaves any existing [target] untouched if writing fails midway.
     */
    fun writeAtomicText(target: File, content: String) {
        val parent = target.parentFile ?: throw IOException("Target file has no parent directory: $target")
        if (!parent.exists()) parent.mkdirs()
        val tmp = File(parent, ".${target.name}.${System.nanoTime()}.tmp")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
                runCatching { out.fd.sync() }
            }
            if (!tmp.renameTo(target)) {
                // Fallback on filesystems where renameTo cannot overwrite an existing file.
                if (target.exists() && !target.delete()) {
                    throw IOException("Could not replace existing file: ${target.name}")
                }
                if (!tmp.renameTo(target)) {
                    throw IOException("Could not finalize file: ${target.name}")
                }
            }
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
    }

    /** Reads a UTF-8 stream up to [maxBytes], throwing [IOException] if the payload exceeds the limit. */
    fun readStreamBounded(input: InputStream, maxBytes: Long): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBytes) {
                throw IOException("Response exceeds maximum allowed size ($maxBytes bytes).")
            }
            out.write(buf, 0, n)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    fun readBodyBounded(body: ResponseBody?, maxBytes: Long): String {
        if (body == null) return ""
        val contentLength = body.contentLength()
        if (contentLength > maxBytes) {
            throw IOException("Response Content-Length ($contentLength) exceeds limit ($maxBytes bytes).")
        }
        return body.byteStream().use { readStreamBounded(it, maxBytes) }
    }
}
