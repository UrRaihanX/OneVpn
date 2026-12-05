package com.urraihanx.onevpn.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {
    @Test fun bytes() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("1023 B", formatBytes(1023))
        assertEquals("1.0 KB", formatBytes(1024))
        assertEquals("1.5 MB", formatBytes(1_572_864))
        assertEquals("2.00 GB", formatBytes(2L * 1024 * 1024 * 1024))
    }

    @Test fun negativeBytesAreZero() = assertEquals("0 B", formatBytes(-5))

    @Test fun speed() = assertEquals("1.0 KB/s", formatSpeed(1024))

    @Test fun duration() {
        assertEquals("00:00:00", formatDuration(0))
        assertEquals("00:01:05", formatDuration(65))
        assertEquals("01:00:00", formatDuration(3600))
        assertEquals("27:46:40", formatDuration(100_000))
        assertEquals("00:00:00", formatDuration(-1))
    }
}
