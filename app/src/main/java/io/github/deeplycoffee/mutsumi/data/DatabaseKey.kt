package io.github.deeplycoffee.mutsumi.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class DatabaseKey(private val context: Context, private val name: String) {
    val file = File(context.noBackupFilesDir, "$name.key")
    private val alias = "mutsumi.database.v1"

    fun install(secret: ByteArray) = synchronized(DatabaseKey::class.java) {
        require(secret.size == 32)
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = (store.getKey(alias,null) as? SecretKey) ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key)
        cipher.updateAAD(name.toByteArray())
        val wrapped = cipher.iv + cipher.doFinal(secret)
        val atomic = AtomicFile(file)
        val out = atomic.startWrite()
        try { out.write(wrapped); atomic.finishWrite(out) } catch (e: Exception) { atomic.failWrite(out); throw e }
    }

    fun load(): ByteArray = synchronized(DatabaseKey::class.java) {
        val atomic = AtomicFile(file)
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = store.getKey(alias, null) as? SecretKey
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        if (file.exists()) {
            checkNotNull(key) { "密钥不可用" }
            val wrapped = atomic.readFully()
            require(wrapped.size == 12 + 32 + 16)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, wrapped, 0, 12))
            cipher.updateAAD(name.toByteArray())
            return@synchronized cipher.doFinal(wrapped, 12, wrapped.size - 12)
        }
        // Losing the envelope must never silently replace an existing database.
        check(!context.getDatabasePath(name).exists()) { "缺少密钥文件" }
        val wrappingKey = key ?: KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
            generateKey()
        }
        val secret = ByteArray(32).also(SecureRandom()::nextBytes)
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey)
        cipher.updateAAD(name.toByteArray())
        val wrapped = cipher.iv + cipher.doFinal(secret)
        val out = atomic.startWrite()
        try {
            out.write(wrapped)
            atomic.finishWrite(out)
        } catch (failure: Exception) {
            atomic.failWrite(out)
            throw failure
        }
        check(atomic.readFully().contentEquals(wrapped))
        secret
    }
}
