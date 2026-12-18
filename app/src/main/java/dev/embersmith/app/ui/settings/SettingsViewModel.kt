package dev.embersmith.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.embersmith.app.data.agent.AgentStore
import dev.embersmith.app.data.agent.EmberAgent
import dev.embersmith.app.data.model.ModelRef
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.data.settings.InvalidKeyException
import dev.embersmith.app.data.settings.ProviderState
import dev.embersmith.app.data.settings.SettingsRepository
import dev.embersmith.app.data.skills.Skill
import dev.embersmith.app.data.skills.SkillInstallException
import dev.embersmith.app.data.skills.SkillStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val providers: List<ProviderState> = ProviderId.entries.map { ProviderState(it) },
    val defaultModel: ModelRef? = null,
    /** Curated ids merged with whatever the saved keys last reported. */
    val models: Map<ProviderId, List<ModelRef>> = emptyMap(),
    val refreshing: Set<ProviderId> = emptySet(),
    val modelError: String? = null,
) {
    val configuredProviders: Set<ProviderId>
        get() = providers.filter { it.configured }.map { it.provider }.toSet()
}

/** State of the key sheet: one save at a time, one error line. */
data class KeySheetStatus(
    val saving: Boolean = false,
    val error: String? = null,
)

/** State of the skills sheet: one install at a time, one status line. */
data class SkillSheetStatus(
    val installing: Boolean = false,
    val message: String? = null,
    val error: String? = null,
)

class SettingsViewModel(
    private val repository: SettingsRepository,
    private val agentStore: AgentStore? = null,
    private val skillStore: SkillStore? = null,
) : ViewModel() {

    val agents: StateFlow<List<EmberAgent>> = agentStore?.state ?: MutableStateFlow(emptyList())
    val skills: StateFlow<List<Skill>> = skillStore?.state ?: MutableStateFlow(emptyList())

    val state: StateFlow<SettingsUiState> = repository.state
        .map {
            SettingsUiState(
                providers = it.providers,
                defaultModel = it.defaultModel,
                models = it.models,
                refreshing = it.refreshing,
                modelError = it.modelError,
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = SettingsUiState(),
        )

    private val _sheetStatus = MutableStateFlow(KeySheetStatus())
    val sheetStatus: StateFlow<KeySheetStatus> = _sheetStatus.asStateFlow()

    private val _skillStatus = MutableStateFlow(SkillSheetStatus())
    val skillStatus: StateFlow<SkillSheetStatus> = _skillStatus.asStateFlow()

    fun saveKey(provider: ProviderId, key: String, accountId: String?, onSaved: () -> Unit) {
        if (_sheetStatus.value.saving) return
        _sheetStatus.value = KeySheetStatus(saving = true)
        viewModelScope.launch {
            try {
                repository.saveCredential(provider, key, accountId)
                _sheetStatus.value = KeySheetStatus()
                onSaved()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: InvalidKeyException) {
                _sheetStatus.value = KeySheetStatus(error = error.message ?: "Key rejected")
            } catch (error: Exception) {
                // A Keystore or DataStore failure must not take the process down.
                _sheetStatus.value = KeySheetStatus(error = "Could not save the key")
            }
        }
    }

    fun removeKey(provider: ProviderId, onRemoved: () -> Unit) {
        viewModelScope.launch {
            try {
                repository.removeCredential(provider)
                _sheetStatus.value = KeySheetStatus()
                onRemoved()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                _sheetStatus.value = KeySheetStatus(error = "Could not remove the key")
            }
        }
    }

    fun setDefaultModel(model: ModelRef) {
        viewModelScope.launch { repository.setDefaultModel(model) }
    }

    fun refreshModels(provider: ProviderId) {
        viewModelScope.launch { repository.refreshModels(provider) }
    }

    fun refreshAllModels() {
        viewModelScope.launch {
            repository.state.value.providers
                .filter { it.configured }
                .forEach { repository.refreshModels(it.provider) }
        }
    }

    fun dismissModelError() {
        repository.dismissModelError()
    }

    fun clearSheetError() {
        if (_sheetStatus.value.error != null) {
            _sheetStatus.value = KeySheetStatus()
        }
    }

    fun saveAgent(agent: EmberAgent) {
        val store = agentStore ?: return
        viewModelScope.launch { store.upsert(agent) }
    }

    fun deleteAgent(id: String) {
        val store = agentStore ?: return
        viewModelScope.launch { store.delete(id) }
    }

    fun installSkill(url: String) {
        val store = skillStore ?: return
        if (_skillStatus.value.installing) return
        if (url.isBlank()) {
            _skillStatus.value = SkillSheetStatus(error = "Paste a GitHub repository link")
            return
        }
        _skillStatus.value = SkillSheetStatus(installing = true)
        viewModelScope.launch {
            try {
                val result = store.install(url)
                val count = result.skills.size
                val message = "Installed " + count + if (count == 1) " skill" else " skills"
                val skipped = if (result.skipped.isEmpty()) {
                    ""
                } else {
                    " · skipped " + result.skipped.joinToString(", ")
                }
                _skillStatus.value = SkillSheetStatus(message = message + skipped)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: SkillInstallException) {
                _skillStatus.value = SkillSheetStatus(error = error.message ?: "Could not install")
            } catch (error: Exception) {
                _skillStatus.value = SkillSheetStatus(error = "Could not install that repository")
            }
        }
    }

    fun removeSkill(id: String) {
        val store = skillStore ?: return
        viewModelScope.launch {
            store.remove(id)
            _skillStatus.value = SkillSheetStatus(message = "Removed skill")
        }
    }

    fun clearSkillStatus() {
        if (_skillStatus.value != SkillSheetStatus()) _skillStatus.value = SkillSheetStatus()
    }

    companion object {
        fun factory(
            repository: SettingsRepository,
            agents: AgentStore? = null,
            skills: SkillStore? = null,
        ) = viewModelFactory {
            initializer { SettingsViewModel(repository, agents, skills) }
        }
    }
}
