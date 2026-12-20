package dev.embersmith.app.data.settings

import dev.embersmith.app.data.keys.StoredCredential
import dev.embersmith.app.data.model.ModelCatalog
import dev.embersmith.app.data.model.ModelRef
import dev.embersmith.app.data.model.ProviderId
import kotlinx.coroutines.flow.StateFlow

enum class ConnectionStatus { NotConfigured, Ready }

data class ProviderState(
    val provider: ProviderId,
    val configured: Boolean = false,
    val accountId: String? = null,
    val model: ModelRef = ModelCatalog.defaultFor(provider),
    val status: ConnectionStatus = ConnectionStatus.NotConfigured,
    /** True only when the provider confirmed a free-tier account (OpenRouter today). */
    val freeTier: Boolean? = null,
)

data class SettingsState(
    val providers: List<ProviderState> = ProviderId.entries.map { ProviderState(it) },
    val defaultModel: ModelRef? = null,
    /** Curated ids merged with whatever the key last reported. */
    val models: Map<ProviderId, List<ModelRef>> = ModelCatalog.byProvider,
    val refreshing: Set<ProviderId> = emptySet(),
    val modelError: String? = null,
) {
    val configuredProviders: List<ProviderState> get() = providers.filter { it.configured }
    val activeModel: ModelRef? get() = defaultModel

    fun modelsFor(provider: ProviderId): List<ModelRef> =
        models[provider] ?: ModelCatalog.byProvider[provider].orEmpty()
}

interface SettingsRepository {
    val state: StateFlow<SettingsState>

    /** Validates and stores a key. Throws [InvalidKeyException] when the provider rejects it. */
    suspend fun saveCredential(provider: ProviderId, key: String, accountId: String?)

    suspend fun removeCredential(provider: ProviderId)

    suspend fun setDefaultModel(model: ModelRef)

    suspend fun credential(provider: ProviderId): StoredCredential?

    /** Asks the provider for its current catalog. Returns the model count, 0 on failure. */
    suspend fun refreshModels(provider: ProviderId): Int = 0

    fun dismissModelError() = Unit
}

class InvalidKeyException(message: String, cause: Throwable? = null) : Exception(message, cause)
