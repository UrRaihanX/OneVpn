package com.urraihanx.onevpn.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManifestVerifierTest {

    private fun hex(s: String): ByteArray {
        val clean = s.replace(Regex("\\s+"), "")
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    @Test fun rfc8032TestVector1EmptyMessage() {
        val pub = hex("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a")
        val sig = hex(
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e06522490155" +
                "5fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b",
        )
        assertTrue(ManifestVerifier.verify(ByteArray(0), sig, pub))
        assertFalse(ManifestVerifier.verify(byteArrayOf(0x00), sig, pub))
    }

    @Test fun rfc8032TestVector2SingleByte() {
        val pub = hex("3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c")
        val msg = hex("72")
        val sig = hex(
            "92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da" +
                "085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00",
        )
        assertTrue(ManifestVerifier.verify(msg, sig, pub))
        val badSig = sig.copyOf().apply { this[0] = (this[0].toInt() xor 1).toByte() }
        assertFalse(ManifestVerifier.verify(msg, badSig, pub))
    }

    @Test fun rfc8032TestVector3TwoBytes() {
        val pub = hex("fc51cd8e6218a1a38da47ed00230f0580816ed13ba3303ac5deb911548908025")
        val msg = hex("af82")
        val sig = hex(
            "6291d657deec24024827e69c3abe01a30ce548a284743a445e3680d7db5ac3ac" +
                "18ff9b538d16f290ae67f760984dc6594a7c15e9716ed28dc027beceea1ec40a",
        )
        assertTrue(ManifestVerifier.verify(msg, sig, pub))
        assertFalse(ManifestVerifier.verify(hex("af83"), sig, pub))
    }

    @Test fun base64VerificationRejectsMalformedInputs() {
        val pubB64 = "11qYAYKxCrfVS/7TyWQHOg7hcvPapiMlrwIaaPcHURo="
        val sigB64 = "5VZDAANgrHKQhuLMgG6CioSHfx645dl02HPgZSJJAVA=" // truncated (32 bytes)
        assertFalse(ManifestVerifier.verifyBase64(ByteArray(0), sigB64, pubB64))
        assertFalse(ManifestVerifier.verifyBase64(ByteArray(0), "!!!not-base64!!!", pubB64))
    }
}
