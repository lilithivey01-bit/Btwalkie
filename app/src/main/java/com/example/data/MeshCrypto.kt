package com.example.data

import android.util.Base64
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object MeshCrypto {
    private const val ALGORITHM = "AES/CBC/PKCS5Padding"

    fun encrypt(plainText: String, passKey: String): String {
        return try {
            val keyBytes = MessageDigest.getInstance("SHA-256").digest(passKey.toByteArray(Charsets.UTF_8))
            val keySpec = SecretKeySpec(keyBytes.copyOfRange(0, 16), "AES")
            val iv = ByteArray(16) // 16-byte blank IV for simple mesh broadcasting
            val ivSpec = IvParameterSpec(iv)

            val cipher = Cipher.getInstance(ALGORITHM)
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, ivSpec)
            val encryptedBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            Base64.encodeToString(encryptedBytes, Base64.NO_WRAP)
        } catch (e: Exception) {
            "ENCRYPTION_ERROR"
        }
    }

    fun decrypt(cipherText: String, passKey: String): String {
        if (cipherText == "ENCRYPTION_ERROR") return "[Decryption Error]"
        return try {
            val keyBytes = MessageDigest.getInstance("SHA-256").digest(passKey.toByteArray(Charsets.UTF_8))
            val keySpec = SecretKeySpec(keyBytes.copyOfRange(0, 16), "AES")
            val iv = ByteArray(16)
            val ivSpec = IvParameterSpec(iv)

            val cipher = Cipher.getInstance(ALGORITHM)
            cipher.init(Cipher.DECRYPT_MODE, keySpec, ivSpec)
            val decodedBytes = Base64.decode(cipherText, Base64.NO_WRAP)
            val decryptedBytes = cipher.doFinal(decodedBytes)
            String(decryptedBytes, Charsets.UTF_8)
        } catch (e: Exception) {
            "[Decryption failed: Bad Key]"
        }
    }
}
