package dev.embersmith.app.data.keys

import dev.embersmith.app.data.model.ProviderId
import kotlinx.serialization.Serializable

@Serializable
data class StoredCredential(
    val provider: ProviderId,
    val key: String,
    val accountId: String? = null,
    /** OpenRouter only: whether the key is on the free tier, learned from /key. */
    val freeTier: Boolean? = null,
)

/**
 * Where provider secrets live: AES-GCM with a key in the Android Keystore, ciphertext in
 * app-private storage. Nothing is backed up and nothing is logged.
 */
interface KeyVault {
    suspend fun put(credential: StoredCredential)
    suspend fun get(provider: ProviderId): StoredCredential?
    suspend fun remove(provider: ProviderId)
    suspend fun has(provider: ProviderId): Boolean
}
