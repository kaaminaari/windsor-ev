package com.anandu.windsor.mg

import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

open class MgException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The server's final word on a login (bad password, daily limit). Retrying only burns daily attempts. */
open class MgLoginRejected(message: String) : MgException(message)

class MgMfaRequired(message: String) : MgLoginRejected(message)

/** A command was sent but nobody knows whether the car carried it out. Never resend it automatically. */
class MgCommandIndeterminate(message: String, cause: Throwable? = null) : MgException(message, cause)

object MgCrypto {
    fun normalizePhone(phone: String): String {
        var digits = phone.filter { it.isDigit() }
        if (digits.length >= 10) digits = digits.takeLast(10)
        if (digits.length != 10) throw MgException("Use your 10 digit mobile number")
        return digits
    }

    /** Same derivation as the Python client, so the server sees one stable device per phone number. */
    fun deviceId(phone: String): String {
        val seed = sha256Hex("mg-ismart-india:${normalizePhone(phone)}")
        return ("haos-mg-ismart-india-$seed" + "0".repeat(120)).take(103)
    }

    fun md5Hex(value: String): String = hex(MessageDigest.getInstance("MD5").digest(value.toByteArray()))

    fun sha256Hex(value: String): String = hex(MessageDigest.getInstance("SHA-256").digest(value.toByteArray()))

    fun hmacSha256Hex(key: String, message: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key.toByteArray(), "HmacSHA256"))
        return hex(mac.doFinal(message.toByteArray()))
    }

    fun tapSignature(body: String): String = hmacSha256Hex(md5Hex(body.substring(1, body.length / 2)), body)

    fun gatewaySignature(path: String, timestamp: String, contentType: String = "application/json"): String {
        val part1 = md5Hex(path)
        val part2 = md5Hex(part1 + timestamp + "1" + contentType)
        val key = md5Hex(part2 + timestamp)
        return hmacSha256Hex(key, path + timestamp + "1" + contentType)
    }

    /** The app never sends the 4-digit PIN itself, only this hash. */
    fun hashControlPin(pin: String): String {
        if (!Regex("\\d{4}").matches(pin)) throw MgException("The PIN must be exactly 4 digits")
        return md5Hex("${pin}00").uppercase()
    }

    fun decryptGatewayBody(encrypted: String, timestamp: String, contentType: String): String {
        val key = unhex(md5Hex(timestamp + "1" + contentType))
        val iv = unhex(md5Hex(timestamp))
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return String(cipher.doFinal(unhex(encrypted.trim())))
    }

    fun hex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        bytes.forEach { append("%02x".format(it.toInt() and 0xFF)) }
    }

    fun unhex(text: String): ByteArray {
        if (text.length % 2 != 0) throw MgException("odd-length hex")
        return ByteArray(text.length / 2) { i ->
            val hi = Character.digit(text[i * 2], 16)
            val lo = Character.digit(text[i * 2 + 1], 16)
            if (hi < 0 || lo < 0) throw MgException("invalid hex")
            ((hi shl 4) or lo).toByte()
        }
    }
}
