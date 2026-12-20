package dev.embersmith.app.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dev.embersmith.app.data.agent.AgentStore
import dev.embersmith.app.data.agent.EmberAgent
import dev.embersmith.app.data.chat.ChatEngine
import dev.embersmith.app.data.chat.ChatSession
import dev.embersmith.app.data.chat.SessionStore
import dev.embersmith.app.data.chat.SessionSummary
import dev.embersmith.app.data.chat.titleFor
import dev.embersmith.app.data.model.EmbersmithPrompts
import dev.embersmith.app.data.model.ChatEvent
import dev.embersmith.app.data.model.ChatImage
import dev.embersmith.app.data.model.ChatMessage
import dev.embersmith.app.data.model.ChatRequest
import dev.embersmith.app.data.model.MessageState
import dev.embersmith.app.data.model.ModelCatalog
import dev.embersmith.app.data.model.ModelRef
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.data.model.Role
import dev.embersmith.app.data.model.ToolRun
import dev.embersmith.app.data.model.ToolRunState
import dev.embersmith.app.data.net.ProviderErrorKind
import dev.embersmith.app.data.settings.SettingsRepository
import dev.embersmith.app.data.skills.Skill
import dev.embersmith.app.data.skills.SkillMarkdown
import dev.embersmith.app.data.skills.SkillMentions
import dev.embersmith.app.data.skills.SkillStore
import dev.embersmith.app.data.workspace.FileDiff
import dev.embersmith.app.data.workspace.PatchResult
import dev.embersmith.app.data.workspace.SafWorkspaceRepository
import dev.embersmith.app.data.workspace.UnifiedDiff
import dev.embersmith.app.data.workspace.WorkspaceRepository
import dev.embersmith.app.data.workspace.WorkspaceState
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A file change that was written, kept just long enough to undo it. */
data class AppliedDiff(
    val messageId: String,
    val path: String,
    /** Null means the file was created by this change, so undo deletes it. */
    val previous: String?,
    val at: Long = System.currentTimeMillis(),
)

data class ChatUiState(
    val model: ModelRef? = null,
    val messages: List<ChatMessage> = emptyList(),
    val input: String = "",
    val streaming: Boolean = false,
    val restoring: Boolean = true,
    val sessionId: String? = null,
    val customTitle: String? = null,
    val sessions: List<SessionSummary> = emptyList(),
    val workspace: WorkspaceState = WorkspaceState(),
    val attachedFiles: List<String> = emptyList(),
    val fallbackModel: ModelRef? = null,
    val diffDecisions: Map<String, Boolean> = emptyMap(),
    val appliedDiffs: Map<String, AppliedDiff> = emptyMap(),
    val diffBusy: Set<String> = emptySet(),
    val diffError: String? = null,
    val exportText: String? = null,
    val models: Map<ProviderId, List<ModelRef>> = emptyMap(),
    val configuredProviders: Set<ProviderId> = emptySet(),
    val refreshingProviders: Set<ProviderId> = emptySet(),
    val modelError: String? = null,
    val freeTierProviders: Set<ProviderId> = emptySet(),
    val skills: List<Skill> = emptyList(),
    val agents: List<EmberAgent> = emptyList(),
) {
    val canSend: Boolean get() = !restoring && model != null && input.isNotBlank() && !streaming

    /** A custom rename wins; otherwise the first ask names the session. */
    val title: String get() = customTitle?.takeIf { it.isNotBlank() } ?: titleFor(messages)

    val attachedSet: Set<String> get() = attachedFiles.toSet()

    fun decisionFor(messageId: String, path: String, hunk: Int): Boolean? =
        diffDecisions[ChatViewModel.hunkKey(messageId, path, hunk)]

    fun appliedFor(messageId: String, path: String): AppliedDiff? =
        appliedDiffs[ChatViewModel.appliedKey(messageId, path)]
}

class ChatViewModel(
    private val settings: SettingsRepository,
    private val engine: ChatEngine,
    private val sessions: SessionStore,
    private val workspace: WorkspaceRepository? = null,
    private val skills: SkillStore? = null,
    private val agents: AgentStore? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private var streamJob: Job? = null
    private var sessionCreatedAt = System.currentTimeMillis()

    /** Sessions deleted this run; an in-flight save must not resurrect one. */
    private val deletedSessions = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            val summaries = runCatching { sessions.list() }.getOrDefault(emptyList())
            val newest = summaries.firstOrNull()?.let { summary ->
                runCatching { sessions.load(summary.id) }.getOrNull()
            }
            if (newest != null) {
                sessionCreatedAt = newest.createdAt
            }
            _state.update {
                it.copy(
                    messages = newest?.messages.orEmpty(),
                    sessionId = newest?.id,
                    customTitle = newest?.customTitle,
                    attachedFiles = newest?.attachedFiles.orEmpty(),
                    sessions = summaries,
                    restoring = false,
                )
            }
        }
        viewModelScope.launch {
            settings.state.collect { settingsState ->
                _state.update {
                    it.copy(
                        model = settingsState.activeModel,
                        models = settingsState.models,
                        configuredProviders = settingsState.providers
                            .filter { provider -> provider.configured }
                            .map { provider -> provider.provider }
                            .toSet(),
                        refreshingProviders = settingsState.refreshing,
                        modelError = settingsState.modelError,
                        freeTierProviders = settingsState.providers
                            .filter { provider -> provider.freeTier == true }
                            .map { provider -> provider.provider }
                            .toSet(),
                        attachedFiles = if (settingsState.activeModel?.vision == false) {
                            it.attachedFiles.filterNot(SafWorkspaceRepository::isImagePath)
                        } else {
                            it.attachedFiles
                        },
                    )
                }
            }
        }
        workspace?.let { repository ->
            viewModelScope.launch {
                repository.state.collect { workspaceState ->
                    _state.update { it.copy(workspace = workspaceState) }
                }
            }
        }
        skills?.let { store ->
            viewModelScope.launch {
                store.state.collect { installed -> _state.update { it.copy(skills = installed) } }
            }
        }
        agents?.let { store ->
            viewModelScope.launch {
                store.state.collect { configured -> _state.update { it.copy(agents = configured) } }
            }
        }
    }

    fun onInputChange(value: String) {
        _state.update { it.copy(input = value) }
    }

    fun useStarter(text: String) {
        _state.update { it.copy(input = text) }
    }

    fun send() {
        val current = _state.value
        val model = current.model ?: return
        if (!current.canSend) return

        val sessionId = current.sessionId ?: UUID.randomUUID().toString().also {
            sessionCreatedAt = System.currentTimeMillis()
        }
        val userText = current.input.trim()
        val userMessage = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = Role.User,
            text = userText,
        )
        val assistantMessage = newAssistant(model)
        _state.update {
            it.copy(
                sessionId = sessionId,
                messages = it.messages + userMessage + assistantMessage,
                input = "",
                streaming = true,
                fallbackModel = null,
                diffError = null,
            )
        }
        persist()
        stream(assistantMessage.id, model, userText)
    }

    fun stop() {
        streamJob?.cancel()
        streamJob = null
        _state.update { current ->
            current.copy(
                streaming = false,
                messages = current.messages
                    // Stop before the first token should not leave an empty bubble behind.
                    .filterNot { it.state == MessageState.Streaming && it.text.isBlank() }
                    .map {
                        if (it.state == MessageState.Streaming) {
                            it.copy(
                                state = MessageState.Complete,
                                toolRuns = it.toolRuns.map { run ->
                                    if (run.state == ToolRunState.Running) {
                                        run.copy(state = ToolRunState.Failed, detail = "Interrupted")
                                    } else {
                                        run
                                    }
                                },
                            )
                        } else {
                            it
                        }
                    },
            )
        }
        persist()
    }

    fun retry() {
        val current = _state.value
        val model = current.model ?: return
        if (current.streaming || current.restoring) return
        // Only the latest reply can be retried without dropping later turns.
        val failedIndex = current.messages.indexOfLast { it.role == Role.Assistant }
        if (failedIndex < 0) return
        val failed = current.messages[failedIndex]
        if (failed.state != MessageState.Failed) return
        if (failed.retryAfterAt != null && failed.retryAfterAt > System.currentTimeMillis()) return

        val kept = current.messages.take(failedIndex)
        val assistantMessage = newAssistant(model)
        _state.update {
            it.copy(
                messages = kept + assistantMessage,
                streaming = true,
                fallbackModel = null,
                diffError = null,
            )
        }
        stream(assistantMessage.id, model)
    }

    /** Re-run the last ask, replacing the last reply whether it finished or failed. */
    fun regenerate() {
        val current = _state.value
        val model = current.model ?: return
        if (current.streaming || current.restoring) return
        val index = current.messages.indexOfLast { it.role == Role.Assistant }
        if (index < 0) return
        val kept = current.messages.take(index)
        val assistantMessage = newAssistant(model)
        _state.update {
            it.copy(
                messages = kept + assistantMessage,
                streaming = true,
                fallbackModel = null,
                diffError = null,
            )
        }
        stream(assistantMessage.id, model)
    }

    /** Switch to the model offered after a retired one, then retry the failed ask. */
    fun useFallbackModel() {
        val fallback = _state.value.fallbackModel ?: return
        switchModel(fallback)
        retry()
    }

    fun switchModel(model: ModelRef) {
        _state.update {
            it.copy(
                model = model,
                fallbackModel = null,
                attachedFiles = if (model.vision) {
                    it.attachedFiles
                } else {
                    it.attachedFiles.filterNot(SafWorkspaceRepository::isImagePath)
                },
            )
        }
        viewModelScope.launch { settings.setDefaultModel(model) }
        persist()
    }

    fun newSession() {
        streamJob?.cancel()
        streamJob = null
        if (_state.value.messages.isNotEmpty()) persist()
        sessionCreatedAt = System.currentTimeMillis()
        _state.update {
            it.copy(
                sessionId = null,
                messages = emptyList(),
                input = "",
                streaming = false,
                customTitle = null,
                attachedFiles = emptyList(),
                fallbackModel = null,
                diffDecisions = emptyMap(),
                appliedDiffs = emptyMap(),
                diffError = null,
                exportText = null,
            )
        }
        viewModelScope.launch { refreshSessions() }
    }

    fun openSession(id: String) {
        if (id == _state.value.sessionId) return
        streamJob?.cancel()
        streamJob = null
        if (_state.value.messages.isNotEmpty()) persist()
        viewModelScope.launch {
            val session = runCatching { sessions.load(id) }.getOrNull() ?: return@launch
            sessionCreatedAt = session.createdAt
            _state.update {
                it.copy(
                    sessionId = session.id,
                    messages = session.messages,
                    customTitle = session.customTitle,
                    attachedFiles = session.attachedFiles,
                    input = "",
                    streaming = false,
                    fallbackModel = null,
                    diffDecisions = emptyMap(),
                    appliedDiffs = emptyMap(),
                    diffError = null,
                )
            }
            refreshSessions()
        }
    }

    fun renameSession(id: String, title: String) {
        viewModelScope.launch {
            val renamed = runCatching { sessions.rename(id, title) }.getOrNull()
            if (renamed != null && id == _state.value.sessionId) {
                _state.update { it.copy(customTitle = renamed.customTitle) }
            }
            refreshSessions()
        }
    }

    fun deleteSession(id: String) {
        deletedSessions += id
        if (id == _state.value.sessionId) {
            streamJob?.cancel()
            streamJob = null
        }
        viewModelScope.launch {
            runCatching { sessions.delete(id) }
            if (id == _state.value.sessionId) {
                sessionCreatedAt = System.currentTimeMillis()
                _state.update {
                    it.copy(
                        sessionId = null,
                        messages = emptyList(),
                        customTitle = null,
                        attachedFiles = emptyList(),
                        streaming = false,
                        diffDecisions = emptyMap(),
                        appliedDiffs = emptyMap(),
                    )
                }
                val next = runCatching { sessions.list() }.getOrDefault(emptyList()).firstOrNull()
                if (next != null) openSession(next.id)
            }
            refreshSessions()
        }
    }

    fun exportActiveSession() {
        val id = _state.value.sessionId ?: return
        exportSession(id)
    }

    fun exportSession(id: String) {
        viewModelScope.launch {
            val text = runCatching { sessions.exportMarkdown(id) }.getOrNull()
            if (text != null) _state.update { it.copy(exportText = text) }
        }
    }

    fun refreshModels(provider: ProviderId) {
        viewModelScope.launch { settings.refreshModels(provider) }
    }

    fun refreshAllModels() {
        viewModelScope.launch {
            _state.value.configuredProviders.forEach { provider -> settings.refreshModels(provider) }
        }
    }

    fun dismissModelError() {
        settings.dismissModelError()
    }

    fun clearExport() {
        if (_state.value.exportText != null) _state.update { it.copy(exportText = null) }
    }

    fun openWorkspace(treeUri: String) {
        val repository = workspace ?: return
        resetWorkspaceContext()
        viewModelScope.launch { repository.open(treeUri) }
    }

    fun openAppWorkspace(name: String) {
        val repository = workspace ?: return
        resetWorkspaceContext()
        viewModelScope.launch { repository.openAppWorkspace(name) }
    }

    fun setWorkspaceDirectory(path: String) {
        val repository = workspace ?: return
        resetWorkspaceContext()
        viewModelScope.launch { repository.setDirectory(path) }
    }

    fun createWorkspaceFolder(path: String) {
        val repository = workspace ?: return
        viewModelScope.launch {
            val created = repository.createDirectory(path)
            if (!created) {
                _state.update { it.copy(diffError = "Could not create folder $path") }
            }
        }
    }

    private fun resetWorkspaceContext() {
        // Paths are relative to the working directory, so they cannot survive changing it.
        _state.update {
            it.copy(
                attachedFiles = emptyList(),
                diffDecisions = emptyMap(),
                appliedDiffs = emptyMap(),
                diffError = null,
            )
        }
        persist()
    }

    fun closeWorkspace() {
        val repository = workspace ?: return
        viewModelScope.launch {
            repository.close()
            _state.update { it.copy(attachedFiles = emptyList()) }
            persist()
        }
    }

    fun refreshWorkspace() {
        val repository = workspace ?: return
        viewModelScope.launch { repository.refresh() }
    }

    /** Creates an empty file of any type in the working directory. */
    fun createFile(path: String) {
        val repository = workspace ?: return
        if (path.isBlank()) return
        viewModelScope.launch {
            val created = repository.createFile(path)
            if (!created) {
                _state.update { it.copy(diffError = "Could not create $path") }
            }
        }
    }

    fun toggleAttachment(path: String) {
        val current = _state.value
        if (current.workspace.files.firstOrNull { it.path == path }?.directory == true) return
        val image = SafWorkspaceRepository.isImagePath(path)
        if (image && current.model?.vision != true) {
            _state.update { it.copy(diffError = "Pick a vision-capable model to attach images") }
            return
        }
        if (image && path !in current.attachedSet) {
            val images = current.attachedFiles.filter(SafWorkspaceRepository::isImagePath)
            if (images.size >= MAX_IMAGES) {
                _state.update { it.copy(diffError = "Up to $MAX_IMAGES images at a time") }
                return
            }
            val totalBytes = (images + path).sumOf { imagePath ->
                current.workspace.files.firstOrNull { it.path == imagePath }?.size ?: 0L
            }
            if (totalBytes > MAX_TOTAL_IMAGE_BYTES) {
                _state.update { it.copy(diffError = "Images are limited to 12 MB per ask") }
                return
            }
        }
        val attached = if (path in current.attachedSet) {
            current.attachedFiles - path
        } else {
            if (current.attachedFiles.size >= MAX_ATTACHMENTS) {
                _state.update { it.copy(diffError = "Up to $MAX_ATTACHMENTS files at a time") }
                return
            }
            current.attachedFiles + path
        }
        _state.update { it.copy(attachedFiles = attached, diffError = null) }
        persist()
    }

    fun decideHunk(messageId: String, path: String, hunk: Int, accepted: Boolean) {
        val key = hunkKey(messageId, path, hunk)
        _state.update { it.copy(diffDecisions = it.diffDecisions + (key to accepted), diffError = null) }
    }

    fun approveAllHunks(messageId: String, file: FileDiff) {
        val path = file.path ?: return
        val keys = file.hunks.indices.associate { hunkKey(messageId, path, it) to true }
        _state.update { it.copy(diffDecisions = it.diffDecisions + keys, diffError = null) }
    }

    fun applyDiff(messageId: String, file: FileDiff) {
        val path = file.path ?: return
        val repository = workspace
        if (repository == null || !_state.value.workspace.open) {
            _state.update { it.copy(diffError = "Open a workspace folder before applying a diff") }
            return
        }
        val key = appliedKey(messageId, path)
        if (key in _state.value.diffBusy || key in _state.value.appliedDiffs) return

        val accepted = file.hunks.indices
            .filter { _state.value.decisionFor(messageId, path, it) == true }
            .toSet()
        if (accepted.isEmpty() && !file.isDelete) {
            _state.update { it.copy(diffError = "Approve at least one hunk first") }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(diffBusy = it.diffBusy + key, diffError = null) }
            try {
                if (file.isNew) {
                    val exists = _state.value.workspace.files.any { it.path == path && !it.directory } ||
                        repository.read(path) != null
                    if (exists) {
                        _state.update {
                            it.copy(diffError = "$path already exists; ask for a modification diff instead")
                        }
                        return@launch
                    }
                }
                val original = if (file.isNew) "" else repository.read(path)
                if (!file.isNew && original == null) {
                    _state.update { it.copy(diffError = "Could not read $path") }
                    return@launch
                }
                if (file.isDelete) {
                    if (!repository.delete(path)) {
                        _state.update { it.copy(diffError = "Could not delete $path") }
                        return@launch
                    }
                    _state.update {
                        it.copy(
                            appliedDiffs = it.appliedDiffs + (key to AppliedDiff(messageId, path, original)),
                        )
                    }
                    return@launch
                }

                when (val result = UnifiedDiff.apply(original.orEmpty(), file, accepted)) {
                    is PatchResult.Failed -> _state.update { it.copy(diffError = result.reason) }
                    is PatchResult.Applied -> {
                        if (repository.write(path, result.content)) {
                            _state.update {
                                it.copy(
                                    appliedDiffs = it.appliedDiffs + (
                                        key to AppliedDiff(
                                            messageId = messageId,
                                            path = path,
                                            previous = if (file.isNew) null else original,
                                        )
                                        ),
                                )
                            }
                        } else {
                            _state.update { it.copy(diffError = "Could not write $path") }
                        }
                    }
                }
            } finally {
                _state.update { it.copy(diffBusy = it.diffBusy - key) }
            }
        }
    }

    fun undoDiff(messageId: String, path: String) {
        val repository = workspace ?: return
        val key = appliedKey(messageId, path)
        val applied = _state.value.appliedDiffs[key] ?: return
        viewModelScope.launch {
            val ok = if (applied.previous == null) {
                repository.delete(path)
            } else {
                repository.write(path, applied.previous)
            }
            if (ok) {
                _state.update { it.copy(appliedDiffs = it.appliedDiffs - key) }
            } else {
                _state.update { it.copy(diffError = "Could not undo $path") }
            }
        }
    }

    fun dismissDiffError() {
        if (_state.value.diffError != null) _state.update { it.copy(diffError = null) }
    }

    private fun newAssistant(model: ModelRef) = ChatMessage(
        id = UUID.randomUUID().toString(),
        role = Role.Assistant,
        text = "",
        modelLabel = model.label,
        state = MessageState.Streaming,
    )

    private fun stream(assistantId: String, model: ModelRef, userText: String? = null) {
        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            val request = ChatRequest(
                model = model,
                messages = _state.value.messages.filter { it.id != assistantId },
                systemPrompt = systemPromptWithContext(userText),
                images = attachedImagePayloads(),
            )
            try {
                engine.stream(request).collect { event ->
                    when (event) {
                        is ChatEvent.Delta -> appendText(assistantId, event.text)
                        is ChatEvent.Usage -> updateUsage(assistantId, event)
                        is ChatEvent.Tool -> updateToolRun(assistantId, event.run)
                        ChatEvent.Done -> {
                            val message = _state.value.messages.firstOrNull { it.id == assistantId }
                            val text = message?.text.orEmpty()
                            if (text.isBlank() && message?.toolRuns.isNullOrEmpty()) {
                                finish(assistantId, MessageState.Failed, "The model returned nothing")
                            } else {
                                finish(assistantId, MessageState.Complete, null)
                            }
                        }

                        is ChatEvent.Failed -> {
                            val fallback = if (event.kind == ProviderErrorKind.NotFound) {
                                ModelCatalog.next(
                                    provider = model.provider,
                                    excludeId = model.id,
                                    extra = _state.value.models[model.provider].orEmpty(),
                                )
                            } else {
                                null
                            }
                            finish(
                                assistantId = assistantId,
                                messageState = MessageState.Failed,
                                error = event.message,
                                kind = event.kind,
                                retryAfterMs = event.retryAfterMs,
                                fallback = fallback,
                            )
                        }
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                finish(assistantId, MessageState.Failed, "Request failed")
            }
        }
    }

    /** Read the attached files once per turn; the model sees plain text with a path label. */
    private suspend fun systemPromptWithContext(userText: String?): String {
        val current = _state.value
        val repository = workspace
        val builder = StringBuilder(EmbersmithPrompts.system)
        if (repository != null && current.attachedFiles.isNotEmpty()) {
            builder.append("\n\nWorkspace: ")
            builder.append(current.workspace.name ?: "open folder")
            builder.append(". These files are attached as context and may be truncated:\n")
            var budget = MAX_CONTEXT_CHARS
            current.attachedFiles.forEach { path ->
                if (budget <= 0) return@forEach
                if (SafWorkspaceRepository.isImagePath(path)) return@forEach
                val text = repository.read(path) ?: return@forEach
                val clipped = text.take(minOf(MAX_FILE_CHARS, budget))
                builder.append("\n<file path=\"").append(path).append("\">\n")
                builder.append(clipped)
                if (clipped.length < text.length) builder.append("\n… truncated …")
                builder.append("\n</file>\n")
                budget -= clipped.length
            }
            builder.append("\nWhen you change a file, reply with a unified diff fenced as ```diff, ")
            builder.append("using --- a/path and +++ b/path.\n")
        }
        builder.append(skillPrompt(current, userText))
        return builder.toString()
    }

    /** Installed skills stay metadata-only until the user mentions one with @. */
    private fun skillPrompt(current: ChatUiState, userText: String?): String {
        if (current.skills.isEmpty() && current.agents.isEmpty()) return ""
        val mentioned = SkillMentions.match(
            text = userText ?: current.messages.lastOrNull { it.role == Role.User }?.text.orEmpty(),
            skills = current.skills,
            agents = current.agents.map { it.name },
        )
        val builder = StringBuilder()
        if (current.skills.isNotEmpty()) {
            builder.append("\n\n## Installed skills\n")
            builder.append("The user can invoke a skill by typing @name in the composer. ")
            builder.append("A skill is a set of instructions, never code that Embersmith runs. ")
            builder.append("Follow a skill's instructions when the user mentions it.\n")
            current.skills.take(20).forEach { skill ->
                builder.append("- ").append(skill.name).append(": ")
                builder.append(skill.description.replace('\n', ' ').take(160)).append('\n')
            }
        }
        mentioned.skills.forEach { skill ->
            builder.append("\n## Skill: ").append(skill.name).append("\n")
            builder.append(SkillMarkdown.body(skill.body).take(MAX_SKILL_CHARS))
            builder.append('\n')
        }
        if (mentioned.agents.isNotEmpty()) {
            builder.append("\n## Addressed EmberAgents\n")
            mentioned.agents.forEach { name ->
                builder.append("The user addressed the EmberAgent \"@").append(name).append("\". ")
                builder.append("Delegate the request with ember_agent(name=\"").append(name).append("\", ")
                builder.append("mission=...), then report what it found.\n")
            }
        }
        return builder.toString()
    }

    /** Replace the partial @query in the composer with a full mention. */
    fun insertMention(name: String) {
        _state.update { it.copy(input = SkillMentions.replaceQuery(it.input, name)) }
    }

    /** Images ride on the request, not the session JSON, so chats do not store base64 blobs. */
    private suspend fun attachedImagePayloads(): List<ChatImage> {
        val current = _state.value
        val repository = workspace
        val paths = current.attachedFiles.filter(SafWorkspaceRepository::isImagePath)
        // Keep the ordinary text-only turn on the caller dispatcher.
        if (repository == null || current.model?.vision != true || paths.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            if (paths.size > MAX_IMAGES) {
                _state.update { it.copy(diffError = "Keep at most $MAX_IMAGES images attached") }
                return@withContext emptyList()
            }
            var totalBytes = 0
            val images = mutableListOf<ChatImage>()
            paths.forEach { path ->
                val bytes = repository.readBytes(path) ?: return@forEach
                totalBytes += bytes.size
                if (totalBytes > MAX_TOTAL_IMAGE_BYTES) {
                    _state.update { it.copy(diffError = "Images are limited to 12 MB per ask") }
                    return@withContext emptyList()
                }
                images += ChatImage(
                    path = path,
                    mime = SafWorkspaceRepository.mimeForImage(path),
                    data = Base64.getEncoder().encodeToString(bytes),
                )
            }
            images
        }
    }

    private fun updateToolRun(assistantId: String, run: ToolRun) {
        _state.update { current ->
            current.copy(
                messages = current.messages.map {
                    if (it.id == assistantId) {
                        it.copy(toolRuns = it.toolRuns.filterNot { existing -> existing.id == run.id } + run)
                    } else {
                        it
                    }
                },
            )
        }
    }

    private fun appendText(assistantId: String, delta: String) {
        _state.update { current ->
            current.copy(
                messages = current.messages.map {
                    if (it.id == assistantId) it.copy(text = it.text + delta) else it
                },
            )
        }
    }

    private fun updateUsage(assistantId: String, event: ChatEvent.Usage) {
        _state.update { current ->
            current.copy(
                messages = current.messages.map {
                    if (it.id == assistantId) {
                        it.copy(
                            tokensIn = event.usage.input ?: it.tokensIn,
                            tokensOut = event.usage.output ?: it.tokensOut,
                        )
                    } else {
                        it
                    }
                },
            )
        }
    }

    private fun finish(
        assistantId: String,
        messageState: MessageState,
        error: String?,
        kind: ProviderErrorKind? = null,
        retryAfterMs: Long? = null,
        fallback: ModelRef? = null,
    ) {
        val retryAt = retryAfterMs?.let { System.currentTimeMillis() + it }
        _state.update { current ->
            current.copy(
                streaming = false,
                fallbackModel = fallback ?: current.fallbackModel.takeIf { messageState != MessageState.Complete },
                messages = current.messages.map {
                    if (it.id == assistantId) {
                        it.copy(
                            state = messageState,
                            error = error,
                            errorKind = kind,
                            retryAfterAt = retryAt,
                        )
                    } else {
                        it
                    }
                },
            )
        }
        persist()
    }

    private fun persist() {
        val current = _state.value
        val id = current.sessionId ?: return
        if (current.messages.isEmpty()) return
        val snapshot = ChatSession(
            id = id,
            messages = current.messages,
            customTitle = current.customTitle,
            createdAt = sessionCreatedAt,
            updatedAt = System.currentTimeMillis(),
            attachedFiles = current.attachedFiles,
            model = current.model,
        )
        viewModelScope.launch {
            if (id in deletedSessions) return@launch
            runCatching { sessions.save(snapshot) }
            refreshSessions()
        }
    }

    private suspend fun refreshSessions() {
        val summaries = runCatching { sessions.list() }.getOrDefault(emptyList())
        _state.update { it.copy(sessions = summaries) }
    }

    companion object {
        private const val MAX_ATTACHMENTS = 12
        private const val MAX_IMAGES = 4
        private const val MAX_TOTAL_IMAGE_BYTES = 12 * 1024 * 1024
        private const val MAX_CONTEXT_CHARS = 60_000
        private const val MAX_FILE_CHARS = 20_000
        private const val MAX_SKILL_CHARS = 6_000

        fun hunkKey(messageId: String, path: String, hunk: Int) = "$messageId|$path|$hunk"
        fun appliedKey(messageId: String, path: String) = "$messageId|$path"

        fun factory(
            settings: SettingsRepository,
            engine: ChatEngine,
            sessions: SessionStore,
            workspace: WorkspaceRepository?,
            skills: SkillStore? = null,
            agents: AgentStore? = null,
        ) = viewModelFactory {
            initializer { ChatViewModel(settings, engine, sessions, workspace, skills, agents) }
        }
    }
}
