package com.example.data

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object MeshCrypto {
    private const val ALGORITHM = "AES/CBC/PKCS5Padding"
    private const val ITERATIONS = 10000
    private const val KEY_LENGTH = 256

    private fun deriveKey(passKey: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passKey.toCharArray(), salt, ITERATIONS, KEY_LENGTH)
        val tmp = factory.generateSecret(spec)
        return SecretKeySpec(tmp.encoded, "AES")
    }

    fun encrypt(plainText: String, passKey: String): String {
        return try {
            val salt = ByteArray(16)
            SecureRandom().nextBytes(salt)
            val keySpec = deriveKey(passKey, salt)
            
            val iv = ByteArray(16)
            SecureRandom().nextBytes(iv)
            val ivSpec = IvParameterSpec(iv)

            val cipher = Cipher.getInstance(ALGORITHM)
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, ivSpec)
            val encryptedBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            
            // Format: SALT (16) + IV (16) + CIPHERTEXT
            val combinedBytes = ByteArray(salt.size + iv.size + encryptedBytes.size)
            System.arraycopy(salt, 0, combinedBytes, 0, salt.size)
            System.arraycopy(iv, 0, combinedBytes, salt.size, iv.size)
            System.arraycopy(encryptedBytes, 0, combinedBytes, salt.size + iv.size, encryptedBytes.size)
            
            Base64.encodeToString(combinedBytes, Base64.NO_WRAP)
        } catch (e: Exception) {
            "ENCRYPTION_ERROR"
        }
    }

    fun decrypt(cipherText: String, passKey: String): String {
        if (cipherText == "ENCRYPTION_ERROR") return "[Decryption Error]"
        return try {
            val combinedBytes = Base64.decode(cipherText, Base64.NO_WRAP)
            if (combinedBytes.size < 32) return "[Decryption failed: Bad Payload]" // 16 salt + 16 iv
            
            val salt = ByteArray(16)
            System.arraycopy(combinedBytes, 0, salt, 0, 16)
            val keySpec = deriveKey(passKey, salt)
            
            val iv = ByteArray(16)
            System.arraycopy(combinedBytes, 16, iv, 0, 16)
            val ivSpec = IvParameterSpec(iv)
            
            val cipherBytesSize = combinedBytes.size - 32
            val cipherBytes = ByteArray(cipherBytesSize)
            System.arraycopy(combinedBytes, 32, cipherBytes, 0, cipherBytesSize)

            val cipher = Cipher.getInstance(ALGORITHM)
            cipher.init(Cipher.DECRYPT_MODE, keySpec, ivSpec)
            val decryptedBytes = cipher.doFinal(cipherBytes)
            String(decryptedBytes, Charsets.UTF_8)
        } catch (e: Exception) {
            "[Decryption failed: Bad Key]"
        }
    }
}
