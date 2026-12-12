package io.github.deeplycoffee.mutsumi

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

// Debug-only portability experiment. This is not the .mutsu archive format.
object BackupProbe {
    fun seal(bytes: ByteArray, password: CharArray): ByteArray {
        val header = ByteArray(28).also(SecureRandom()::nextBytes)
        return header + cipher(Cipher.ENCRYPT_MODE, header, password).doFinal(bytes)
    }

    fun open(bytes: ByteArray, password: CharArray): ByteArray {
        require(bytes.size >= 28 + 16)
        return cipher(Cipher.DECRYPT_MODE, bytes, password).doFinal(bytes, 28, bytes.size - 28)
    }

    private fun cipher(mode: Int, header: ByteArray, password: CharArray): Cipher {
        val spec = PBEKeySpec(password, header.copyOfRange(0, 16), 600000, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, header, 16, 12))
            key.fill(0)
        }
    }
}
