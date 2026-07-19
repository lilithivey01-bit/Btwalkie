package com.example.data

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object MeshCrypto {
    private const val ALGORITHM = "AES/CBC/PKCS5Padding"

    fun encrypt(plainText: String, passKey: String): String {
        return try {
            val keyBytes = MessageDigest.getInstance("SHA-256").digest(passKey.toByteArray(Charsets.UTF_8))
            val keySpec = SecretKeySpec(keyBytes.copyOfRange(0, 16), "AES")
            
            // Generate random 16-byte IV
            val iv = ByteArray(16)
            SecureRandom().nextBytes(iv)
            val ivSpec = IvParameterSpec(iv)

            val cipher = Cipher.getInstance(ALGORITHM)
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, ivSpec)
            val encryptedBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            
            // Prepend IV to ciphertext
            val combinedBytes = ByteArray(iv.size + encryptedBytes.size)
            System.arraycopy(iv, 0, combinedBytes, 0, iv.size)
            System.arraycopy(encryptedBytes, 0, combinedBytes, iv.size, encryptedBytes.size)
            
            Base64.encodeToString(combinedBytes, Base64.NO_WRAP)
        } catch (e: Exception) {
            "ENCRYPTION_ERROR"
        }
    }

    fun decrypt(cipherText: String, passKey: String): String {
        if (cipherText == "ENCRYPTION_ERROR") return "[Decryption Error]"
        return try {
            val keyBytes = MessageDigest.getInstance("SHA-256").digest(passKey.toByteArray(Charsets.UTF_8))
            val keySpec = SecretKeySpec(keyBytes.copyOfRange(0, 16), "AES")
            
            val combinedBytes = Base64.decode(cipherText, Base64.NO_WRAP)
            if (combinedBytes.size < 16) return "[Decryption failed: Bad Payload]"
            
            // Extract IV (first 16 bytes)
            val iv = ByteArray(16)
            System.arraycopy(combinedBytes, 0, iv, 0, 16)
            val ivSpec = IvParameterSpec(iv)
            
            // Extract ciphertext (the rest)
            val cipherBytesSize = combinedBytes.size - 16
            val cipherBytes = ByteArray(cipherBytesSize)
            System.arraycopy(combinedBytes, 16, cipherBytes, 0, cipherBytesSize)

            val cipher = Cipher.getInstance(ALGORITHM)
            cipher.init(Cipher.DECRYPT_MODE, keySpec, ivSpec)
            val decryptedBytes = cipher.doFinal(cipherBytes)
            String(decryptedBytes, Charsets.UTF_8)
        } catch (e: Exception) {
            "[Decryption failed: Bad Key]"
        }
    }
}
