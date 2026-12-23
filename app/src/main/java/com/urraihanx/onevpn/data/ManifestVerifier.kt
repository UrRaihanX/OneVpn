package com.urraihanx.onevpn.data

import java.math.BigInteger
import java.security.MessageDigest

/**
 * Pure-Kotlin RFC 8032 Ed25519 signature verifier for OneVpnServer manifests
 * (`servers_meta.json.sig` and `servers.json.sig`). Zero external dependencies,
 * compatible with Android API 24+.
 */
object ManifestVerifier {

    /**
     * Base64-encoded 32-byte Ed25519 public key corresponding to OneVpnServer's
     * `MANIFEST_SIGNING_PRIVATE_KEY` GitHub Actions secret.
     *
     * When empty, manifest signature enforcement is inactive (allowing unsigned feeds
     * until the signing keypair is provisioned). Once populated, every synced manifest
     * MUST carry a valid `.sig` file signed by the matching private key.
     */
    const val PINNED_PUBLIC_KEY_B64: String = "QsWHJu4IUz2vccf60jv40iEPJljkh+2XcJzILDU0rJg="

    private val ZERO = BigInteger.ZERO
    private val ONE = BigInteger.ONE
    private val TWO = BigInteger.valueOf(2)
    private val P = ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
    private val L = ONE.shiftLeft(252).add(BigInteger("27742317777372353535851937790883648493"))
    private val D = BigInteger.valueOf(-121665)
        .multiply(BigInteger.valueOf(121666).modInverse(P))
        .mod(P)
    private val I = TWO.modPow(P.subtract(ONE).shiftRight(2), P)
    private val EXP_P5_8 = P.subtract(BigInteger.valueOf(5)).shiftRight(3)
    private val B: ExtPoint = run {
        val by = BigInteger.valueOf(4).multiply(BigInteger.valueOf(5).modInverse(P)).mod(P)
        val bx = recoverX(by, 0)!!
        ExtPoint(bx, by, ONE, bx.multiply(by).mod(P))
    }
    private val IDENTITY = ExtPoint(ZERO, ONE, ONE, ZERO)

    private data class ExtPoint(
        val x: BigInteger,
        val y: BigInteger,
        val z: BigInteger,
        val t: BigInteger,
    )

    fun isEnforcementEnabled(): Boolean = PINNED_PUBLIC_KEY_B64.isNotBlank()

    fun verifyBase64(message: ByteArray, signatureBase64: String, publicKeyBase64: String): Boolean {
        val sig = decodeBase64(signatureBase64) ?: return false
        val pub = decodeBase64(publicKeyBase64) ?: return false
        return verify(message, sig, pub)
    }

    fun verify(message: ByteArray, signature: ByteArray, publicKey: ByteArray): Boolean {
        if (signature.size != 64 || publicKey.size != 32) return false
        val rEnc = signature.copyOfRange(0, 32)
        val s = fromLittleEndian(signature.copyOfRange(32, 64))
        if (s < ZERO || s >= L) return false

        val aPoint = decodePoint(publicKey) ?: return false
        val rPoint = decodePoint(rEnc) ?: return false

        val sha512 = MessageDigest.getInstance("SHA-512")
        sha512.update(rEnc)
        sha512.update(publicKey)
        sha512.update(message)
        val k = fromLittleEndian(sha512.digest()).mod(L)

        val lhs = scalarMul(B, s)
        val rhs = pointAdd(rPoint, scalarMul(aPoint, k))
        return pointsEqual(lhs, rhs)
    }

    private fun decodePoint(enc: ByteArray): ExtPoint? {
        if (enc.size != 32) return null
        val copy = enc.copyOf()
        val xSign = (copy[31].toInt() ushr 7) and 1
        copy[31] = (copy[31].toInt() and 0x7F).toByte()
        val y = fromLittleEndian(copy)
        if (y >= P) return null
        val x = recoverX(y, xSign) ?: return null
        return ExtPoint(x, y, ONE, x.multiply(y).mod(P))
    }

    private fun recoverX(y: BigInteger, sign: Int): BigInteger? {
        val y2 = y.multiply(y).mod(P)
        val u = y2.subtract(ONE).mod(P)
        val v = D.multiply(y2).add(ONE).mod(P)
        val v3 = v.multiply(v).mod(P).multiply(v).mod(P)
        val v7 = v3.multiply(v3).mod(P).multiply(v).mod(P)
        var x = u.multiply(v3).mod(P).multiply(u.multiply(v7).mod(P).modPow(EXP_P5_8, P)).mod(P)
        val vx2 = v.multiply(x).mod(P).multiply(x).mod(P)
        if (vx2 != u) {
            if (vx2 != P.subtract(u).mod(P)) return null
            x = x.multiply(I).mod(P)
        }
        if (x == ZERO && sign == 1) return null
        val parity = if (x.testBit(0)) 1 else 0
        if (parity != sign) x = P.subtract(x).mod(P)
        return x
    }

    private fun pointAdd(p1: ExtPoint, p2: ExtPoint): ExtPoint {
        val a = p1.y.subtract(p1.x).multiply(p2.y.subtract(p2.x)).mod(P)
        val b = p1.y.add(p1.x).multiply(p2.y.add(p2.x)).mod(P)
        val c = TWO.multiply(p1.t).multiply(p2.t).multiply(D).mod(P)
        val d = TWO.multiply(p1.z).multiply(p2.z).mod(P)
        val e = b.subtract(a).mod(P)
        val f = d.subtract(c).mod(P)
        val g = d.add(c).mod(P)
        val h = b.add(a).mod(P)
        return ExtPoint(
            x = e.multiply(f).mod(P),
            y = g.multiply(h).mod(P),
            z = f.multiply(g).mod(P),
            t = e.multiply(h).mod(P),
        )
    }

    private fun scalarMul(point: ExtPoint, scalar: BigInteger): ExtPoint {
        var acc = IDENTITY
        var base = point
        var k = scalar
        while (k > ZERO) {
            if (k.testBit(0)) acc = pointAdd(acc, base)
            base = pointAdd(base, base)
            k = k.shiftRight(1)
        }
        return acc
    }

    private fun pointsEqual(p1: ExtPoint, p2: ExtPoint): Boolean {
        val xEq = p1.x.multiply(p2.z).mod(P) == p2.x.multiply(p1.z).mod(P)
        val yEq = p1.y.multiply(p2.z).mod(P) == p2.y.multiply(p1.z).mod(P)
        return xEq && yEq
    }

    private fun fromLittleEndian(bytes: ByteArray): BigInteger {
        val be = ByteArray(bytes.size + 1)
        for (i in bytes.indices) {
            be[bytes.size - i] = bytes[i]
        }
        return BigInteger(be)
    }

    private fun decodeBase64(input: String): ByteArray? {
        val clean = input.filterNot { it.isWhitespace() }
        if (clean.isEmpty() || clean.length % 4 != 0) return null
        val table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val out = ArrayList<Byte>((clean.length * 3) / 4)
        var i = 0
        while (i < clean.length) {
            val c0 = table.indexOf(clean[i])
            val c1 = table.indexOf(clean[i + 1])
            val p2 = clean[i + 2] == '='
            val p3 = clean[i + 3] == '='
            val c2 = if (p2) 0 else table.indexOf(clean[i + 2])
            val c3 = if (p3) 0 else table.indexOf(clean[i + 3])
            if (c0 < 0 || c1 < 0 || c2 < 0 || c3 < 0 || (p2 && !p3)) return null
            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            out.add(((triple ushr 16) and 0xFF).toByte())
            if (!p2) out.add(((triple ushr 8) and 0xFF).toByte())
            if (!p3) out.add((triple and 0xFF).toByte())
            i += 4
        }
        return out.toByteArray()
    }
}
