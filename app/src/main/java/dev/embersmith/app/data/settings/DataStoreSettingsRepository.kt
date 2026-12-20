package dev.embersmith.app.data.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.embersmith.app.data.keys.KeyVault
import dev.embersmith.app.data.keys.StoredCredential
import dev.embersmith.app.data.model.ModelCatalog
import dev.embersmith.app.data.model.ModelRef
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.data.model.ProviderTier
import dev.embersmith.app.data.net.ProviderException
import dev.embersmith.app.data.provider.KeyValidator
import dev.embersmith.app.data.provider.LlmClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val Context.embersmithSettings by preferencesDataStore(name = "embersmith_settings")

private val DEFAULT_MODEL = stringPreferencesKey("default_model")

private fun modelKey(provider: ProviderId) = stringPreferencesKey("model_${provider.name.lowercase()}")

private fun encode(model: ModelRef) = "${model.provider.name}|${model.id}"

private fun decode(value: String): ModelRef? {
    val separator = value.indexOf('|')
    if (separator <= 0) return null
    val provider = ProviderId.entries.firstOrNull { it.name == value.substring(0, separator) } ?: return null
    val id = value.substring(separator + 1)
    if (id.isBlank()) return null
    return ModelCatalog.find(provider, id) ?: ModelRef(provider, id, id)
}

/**
 * Settings and model choice in DataStore, keys in the [KeyVault]. The state is rebuilt from
 * both, so a missing key always shows as "No key added" even if preferences disagree.
 */
class DataStoreSettingsRepository(
    context: Context,
    private val vault: KeyVault,
    private val validator: KeyValidator,
    private val clients: Map<ProviderId, LlmClient> = emptyMap(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : SettingsRepository {

    private val appContext = context.applicationContext
    private val store = appContext.embersmithSettings
    private val cache = ModelCache(appContext)

    /** Remote ids learned from each key. Curated lists live in [ModelCatalog]. */
    private var remoteModels: Map<ProviderId, List<ModelRef>> = cache.load()

    private val _state = MutableStateFlow(SettingsState())
    override val state: StateFlow<SettingsState> = _state.asStateFlow()

    init {
        scope.launch { refresh() }
    }

    override suspend fun saveCredential(provider: ProviderId, key: String, accountId: String?) {
        val trimmedKey = key.trim()
        val trimmedAccount = accountId?.trim()?.ifEmpty { null }

        try {
            validator.validate(provider, trimmedKey, trimmedAccount)
        } catch (providerError: ProviderException) {
            throw InvalidKeyException(providerError.message, providerError)
        } catch (error: Exception) {
            // Never surface a raw transport/Keystore message: it can name hosts or files.
            throw InvalidKeyException("Could not verify the key", error)
        }

        val credential = StoredCredential(provider, trimmedKey, trimmedAccount)
        val tier = clients[provider]?.accountTier(credential)
        vault.put(credential.copy(freeTier = tier?.let { it == ProviderTier.Free }))
        store.edit { preferences ->
            preferences[DEFAULT_MODEL] = preferences[DEFAULT_MODEL]
                ?: encode(ModelCatalog.defaultFor(provider))
            preferences[modelKey(provider)] = preferences[modelKey(provider)]
                ?: ModelCatalog.defaultFor(provider).id
        }
        refresh()
        // A free-tier OpenRouter key only reaches :free models; list them right away so the
        // switcher never offers something the key cannot call.
        if (provider == ProviderId.OpenRouter && tier == ProviderTier.Free) {
            refreshModels(provider)
        }
    }

    override suspend fun removeCredential(provider: ProviderId) {
        vault.remove(provider)
        remoteModels = remoteModels - provider
        cache.save(remoteModels)
        store.edit { preferences ->
            preferences.remove(modelKey(provider))
            val default = preferences[DEFAULT_MODEL]
            if (default != null && default.startsWith("${provider.name}|")) {
                preferences.remove(DEFAULT_MODEL)
            }
        }
        refresh()
    }

    override suspend fun setDefaultModel(model: ModelRef) {
        store.edit { preferences ->
            preferences[DEFAULT_MODEL] = encode(model)
            preferences[modelKey(model.provider)] = model.id
        }
        refresh()
    }

    override suspend fun credential(provider: ProviderId): StoredCredential? = vault.get(provider)

    override suspend fun refreshModels(provider: ProviderId): Int {
        val credential = vault.get(provider)
        if (credential == null) {
            _state.update { it.copy(modelError = "Add a key for ${provider.label} first") }
            return 0
        }
        val client = clients[provider]
        if (client == null) {
            _state.update { it.copy(modelError = "Model refresh is not available for ${provider.label}") }
            return 0
        }

        _state.update { it.copy(refreshing = it.refreshing + provider, modelError = null) }
        return try {
            val tier = client.accountTier(credential)
            if (tier != null) {
                val free = tier == ProviderTier.Free
                if (credential.freeTier != free) {
                    vault.put(credential.copy(freeTier = free))
                    refresh()
                }
            }
            val freeTier = tier == ProviderTier.Free ||
                (tier == null && credential.freeTier == true)
            val listed = client.listModels(credential)
            val ids = if (provider == ProviderId.OpenRouter && freeTier) {
                listed.filter { it.endsWith(":free", ignoreCase = true) }
            } else {
                listed
            }
            if (ids.isEmpty()) {
                _state.update {
                    it.copy(
                        modelError = if (freeTier && listed.isNotEmpty()) {
                            "This free-tier key listed no :free models"
                        } else {
                            "The provider returned no models"
                        },
                    )
                }
                0
            } else {
                val refs = ids.map { ModelCatalog.remote(provider, it) }
                remoteModels = remoteModels + (provider to refs)
                cache.save(remoteModels)
                refresh()
                refs.size
            }
        } catch (error: ProviderException) {
            _state.update { it.copy(modelError = error.message) }
            0
        } catch (error: Exception) {
            _state.update { it.copy(modelError = "Could not refresh the model list") }
            0
        } finally {
            _state.update { it.copy(refreshing = it.refreshing - provider) }
        }
    }

    override fun dismissModelError() {
        if (_state.value.modelError != null) {
            _state.update { it.copy(modelError = null) }
        }
    }

    private suspend fun refresh() {
        val preferences: Preferences = store.data.first()
        val credentials = ProviderId.entries.associateWith { vault.get(it) }
        val models = ProviderId.entries.associateWith { provider ->
            mergedModels(provider, freeTier = credentials[provider]?.freeTier == true)
        }

        val providers = ProviderId.entries.map { provider ->
            val credential = credentials[provider]
            val available = models.getValue(provider)
            val storedModelId = preferences[modelKey(provider)]
            val model = storedModelId?.let { id -> available.firstOrNull { it.id == id } }
                ?: available.firstOrNull()
                ?: ModelCatalog.defaultFor(provider)
            ProviderState(
                provider = provider,
                configured = credential != null,
                accountId = credential?.accountId,
                model = model,
                status = if (credential != null) ConnectionStatus.Ready else ConnectionStatus.NotConfigured,
                freeTier = credential?.freeTier,
            )
        }

        val storedDefault = preferences[DEFAULT_MODEL]?.let(::decode)
        val defaultModel = storedDefault
            ?.let { wanted ->
                providers.firstOrNull { it.configured && it.provider == wanted.provider }
                    ?.let { state -> models.getValue(state.provider).firstOrNull { it.id == wanted.id } }
            }
            ?: providers.firstOrNull { it.configured }?.model

        _state.update {
            it.copy(providers = providers, defaultModel = defaultModel, models = models)
        }
    }

    /**
     * Curated order first, remote-only models after. A provider that no longer lists any
     * curated id (a retired generation) is trusted over the pinned list, which is the point
     * of refresh. Workers AI's search filter is conservative, so it stays a union.
     */
    private fun mergedModels(provider: ProviderId, freeTier: Boolean = false): List<ModelRef> {
        fun List<ModelRef>.onlyReachable(): List<ModelRef> =
            if (provider == ProviderId.OpenRouter && freeTier) {
                filter { it.id.endsWith(":free", ignoreCase = true) }
            } else {
                this
            }

        val curated = ModelCatalog.byProvider[provider].orEmpty().onlyReachable()
        val remote = remoteModels[provider].orEmpty().onlyReachable()
        if (remote.isEmpty()) return curated

        val remoteIds = remote.map { it.id }.toSet()
        val curatedIds = curated.map { it.id }.toSet()
        val keptCurated = curated.filter { it.id in remoteIds }
        val extras = remote.filter { it.id !in curatedIds }

        return when {
            provider == ProviderId.Cloudflare -> curated + extras
            keptCurated.isEmpty() -> remote
            else -> keptCurated + extras
        }
    }
}
