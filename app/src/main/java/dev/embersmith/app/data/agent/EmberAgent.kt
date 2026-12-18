package dev.embersmith.app.data.agent

import android.content.Context
import dev.embersmith.app.data.model.ModelRef
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** A user-configured specialist the chat model can delegate a bounded mission to. */
@Serializable
data class EmberAgent(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val mission: String,
    val model: ModelRef,
)

interface AgentStore {
    val state: StateFlow<List<EmberAgent>>
    suspend fun upsert(agent: EmberAgent)
    suspend fun delete(id: String)
}

/** Small JSON store, consistent with sessions and the model cache; no database needed. */
class FileAgentStore(context: Context) : AgentStore {

    private val file = File(context.filesDir, "emberagents.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()

    private val _state = MutableStateFlow(load())
    override val state: StateFlow<List<EmberAgent>> = _state.asStateFlow()

    override suspend fun upsert(agent: EmberAgent) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val updated = _state.value.filterNot { it.id == agent.id } + agent
                save(updated.sortedBy { it.name.lowercase() })
            }
        }
    }

    override suspend fun delete(id: String) {
        withContext(Dispatchers.IO) {
            mutex.withLock { save(_state.value.filterNot { it.id == id }) }
        }
    }

    private fun load(): List<EmberAgent> = runCatching {
        if (!file.exists()) return emptyList()
        json.decodeFromString<List<EmberAgent>>(file.readText())
            .filter { it.name.isNotBlank() && it.mission.isNotBlank() }
            .sortedBy { it.name.lowercase() }
    }.getOrDefault(emptyList())

    private fun save(agents: List<EmberAgent>) {
        runCatching {
            val temp = File(file.parentFile, "emberagents.json.tmp")
            temp.writeText(json.encodeToString(agents))
            if (!temp.renameTo(file)) {
                file.writeText(temp.readText())
                temp.delete()
            }
            _state.value = agents
        }
    }
}
