package com.ronys.blacksky.tools

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object TotpGenerator {

    fun generate(
        secret: String,
        timestamp: Long = System.currentTimeMillis() / 1000,
        digits: Int = 6,
        period: Int = 30
    ): String {
        require(digits in 6..8) { "digits must be between 6 and 8" }
        require(period > 0) { "period must be positive" }
        val key = decodeBase32(secret)
        val counter = (timestamp / period).toLong()
        val message = ByteArray(8) { i -> ((counter ushr (8 * (7 - i))) and 0xFF).toByte() }
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(key, "HmacSHA1"))
        val digest = mac.doFinal(message)
        val offset = digest[digest.size - 1].toInt() and 0x0F
        var code = ((digest[offset].toInt() and 0x7F) shl 24) or
            ((digest[offset + 1].toInt() and 0xFF) shl 16) or
            ((digest[offset + 2].toInt() and 0xFF) shl 8) or
            (digest[offset + 3].toInt() and 0xFF)
        code = code and 0x7FFFFFFF
        val modulus = Math.pow(10.0, digits.toDouble()).toInt()
        val value = code % modulus
        return value.toString().padStart(digits, '0')
    }

    fun decodeBase32(input: String): ByteArray {
        val clean = input.trim().uppercase().replace(" ", "").replace("=", "")
        val bytes = ArrayList<Byte>()
        var buffer = 0
        var bits = 0
        for (c in clean) {
            val idx = BASE32.indexOf(c)
            if (idx < 0) throw IllegalArgumentException("Invalid base32 character: $c")
            buffer = (buffer shl 5) or idx
            bits += 5
            if (bits >= 8) {
                bits -= 8
                bytes.add(((buffer shr bits) and 0xFF).toByte())
            }
        }
        return bytes.toByteArray()
    }

    fun isValidSecret(secret: String?): Boolean {
        if (secret.isNullOrBlank()) return false
        return try {
            decodeBase32(secret)
            true
        } catch (e: Exception) {
            false
        }
    }
}

private const val BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
