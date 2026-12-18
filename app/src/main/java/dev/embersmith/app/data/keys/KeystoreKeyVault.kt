package dev.embersmith.app.data.keys

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dev.embersmith.app.data.model.ProviderId
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Keys at rest: AES-256-GCM with a non-exportable key in the Android Keystore, ciphertext in
 * app-private storage. The app never logs a key, never backs it up and never sends it
 * anywhere except the provider it belongs to.
 */
class KeystoreKeyVault(context: Context) : KeyVault {

    private val directory by lazy { File(context.filesDir, "vault").apply { mkdirs() } }
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun put(credential: StoredCredential) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val plain = json.encodeToString(StoredCredential.serializer(), credential)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val payload = byteArrayOf(VERSION) + cipher.iv + encrypted
            // Temp file first: a crash mid-write must not leave a half key that then reads
            // as "corrupt" and deletes the previous one.
            val target = fileFor(credential.provider)
            val temp = File(directory, "${target.name}.tmp")
            temp.writeBytes(payload)
            if (!temp.renameTo(target)) {
                target.writeBytes(payload)
                temp.delete()
            }
        }
    }

    override suspend fun get(provider: ProviderId): StoredCredential? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val file = fileFor(provider)
            if (!file.exists()) return@withLock null
            runCatching { decrypt(file) }.getOrElse {
                // Keystore keys can be invalidated (lock screen reset, restore). Treat the
                // entry as gone rather than crashing on every settings read.
                file.delete()
                null
            }
        }
    }

    override suspend fun remove(provider: ProviderId) = withContext(Dispatchers.IO) {
        mutex.withLock {
            fileFor(provider).delete()
            Unit
        }
    }

    override suspend fun has(provider: ProviderId): Boolean = get(provider) != null

    private fun decrypt(file: File): StoredCredential {
        val payload = file.readBytes()
        require(payload.size > VERSION + IV_SIZE) { "Corrupt vault entry" }
        require(payload[0] == VERSION) { "Unsupported vault version" }
        val iv = payload.copyOfRange(1, 1 + IV_SIZE)
        val body = payload.copyOfRange(1 + IV_SIZE, payload.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
        val plain = cipher.doFinal(body).toString(Charsets.UTF_8)
        return json.decodeFromString(StoredCredential.serializer(), plain)
    }

    private fun fileFor(provider: ProviderId) = File(directory, "${provider.name.lowercase()}.bin")

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "embersmith.vault.v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val VERSION: Byte = 1
        const val IV_SIZE = 12
        const val TAG_BITS = 128
    }
}
