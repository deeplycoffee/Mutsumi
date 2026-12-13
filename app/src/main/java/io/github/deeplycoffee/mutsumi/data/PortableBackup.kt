package io.github.deeplycoffee.mutsumi.data

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.File
import android.util.AtomicFile
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Authenticated portable envelope. The encrypted payload is streamed and never written plaintext. */
internal object PortableBackup {
    private val magic = "MUTS".toByteArray(Charsets.US_ASCII)
    private const val VERSION = 1
    private const val ITERATIONS = 310_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val BUFFER_BYTES = 32 * 1024
    const val MAX_BYTES = 512L * 1024 * 1024

    fun encrypt(input: InputStream, output: OutputStream, password: CharArray) {
        require(password.size >= 10)
        val salt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
        val iv = ByteArray(IV_BYTES).also(SecureRandom()::nextBytes)
        val header = magic + byteArrayOf(VERSION.toByte()) + intBytes(ITERATIONS) + salt + iv
        val cipher = cipher(Cipher.ENCRYPT_MODE, password, salt, iv).apply { updateAAD(header) }
        DataOutputStream(output).use { out ->
            out.write(header)
            var size = 0L
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                size += count
                require(size <= MAX_BYTES) { "backup-too-large" }
                val encrypted = cipher.update(buffer, 0, count)
                if (encrypted != null) out.write(encrypted)
            }
            out.write(cipher.doFinal())
            out.flush()
        }
    }

    fun decrypt(input: InputStream, output: OutputStream, password: CharArray) {
        DataInputStream(input).use { source ->
            val header = ByteArray(4 + 1 + 4 + SALT_BYTES + IV_BYTES)
            source.readFully(header)
            require(header.copyOfRange(0,4).contentEquals(magic)) { "unsupported-file" }
            require(header[4].toInt() == VERSION) { "unsupported-version" }
            val iterations = readInt(header,5)
            require(iterations in ITERATIONS..1_000_000) { "invalid-header" }
            val saltStart = 9
            val salt = header.copyOfRange(saltStart,saltStart + SALT_BYTES)
            val iv = header.copyOfRange(saltStart + SALT_BYTES,header.size)
            val cipher = cipher(Cipher.DECRYPT_MODE,password,salt,iv,iterations).apply { updateAAD(header) }
            var size = 0L
            val buffer = ByteArray(BUFFER_BYTES)
            val out = DataOutputStream(output)
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    size += count
                    require(size <= MAX_BYTES + 16) { "backup-too-large" }
                    val plain = cipher.update(buffer,0,count)
                    if (plain != null) out.write(plain)
                }
                try {
                    out.write(cipher.doFinal())
                    out.flush()
                } catch (_: AEADBadTagException) {
                    throw IllegalArgumentException("authentication-failed")
                }
        }
    }

    /** Authenticates into an AtomicFile so a bad password can never replace a verified restore candidate. */
    fun decryptToFile(input: InputStream, target: File, password: CharArray) {
        val atomic = AtomicFile(target)
        val output = atomic.startWrite()
        try {
            decrypt(input,output,password)
            atomic.finishWrite(output)
        } catch (failure: Exception) {
            atomic.failWrite(output)
            throw failure
        } finally {
            password.fill('\u0000')
        }
    }

    private fun cipher(mode: Int, password: CharArray, salt: ByteArray, iv: ByteArray, rounds: Int = ITERATIONS): Cipher {
        val spec = PBEKeySpec(password,salt,rounds,256)
        val key = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally { spec.clearPassword() }
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode,SecretKeySpec(key,"AES"),GCMParameterSpec(128,iv))
            key.fill(0)
        }
    }
    private fun intBytes(n: Int) = byteArrayOf((n ushr 24).toByte(),(n ushr 16).toByte(),(n ushr 8).toByte(),n.toByte())
    private fun readInt(a: ByteArray, i: Int) = (a[i].toInt() and 255 shl 24) or
        (a[i+1].toInt() and 255 shl 16) or (a[i+2].toInt() and 255 shl 8) or (a[i+3].toInt() and 255)
}
