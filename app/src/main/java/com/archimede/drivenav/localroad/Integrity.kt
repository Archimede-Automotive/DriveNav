package com.archimede.drivenav.localroad
import java.io.InputStream
import java.security.MessageDigest

object Integrity {
    /** Caller owns stream. Bounds reading; digest must come from trusted metadata. */
    fun sha256(input: InputStream, maxBytes: Long): String {
        require(maxBytes > 0)
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(32768)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) throw IllegalArgumentException("zero-length read")
            require(count.toLong() <= maxBytes - total) { "input exceeds bound" }
            total += count
            digest.update(buffer, 0, count)
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    fun verify(input: InputStream, expected: String, maxBytes: Long): Boolean {
        require(expected.matches(Regex("[0-9a-fA-F]{64}")))
        return sha256(input, maxBytes).equals(expected, ignoreCase = true)
    }
}
