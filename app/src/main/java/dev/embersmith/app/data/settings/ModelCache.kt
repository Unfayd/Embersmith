package dev.embersmith.app.data.settings

import android.content.Context
import dev.embersmith.app.data.model.ModelCatalog
import dev.embersmith.app.data.model.ModelRef
import dev.embersmith.app.data.model.ProviderId
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class ModelCacheFile(
    val byProvider: Map<String, List<String>> = emptyMap(),
    val fetchedAt: Map<String, Long> = emptyMap(),
)

/**
 * Model ids learned from each provider key, cached in app-private storage. It is a
 * convenience, never a source of truth: a failed refresh leaves the pinned catalog intact.
 */
class ModelCache(context: Context) {

    private val file = File(context.filesDir, "models.json")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(): Map<ProviderId, List<ModelRef>> {
        val cached = runCatching {
            if (!file.exists()) return emptyMap()
            json.decodeFromString<ModelCacheFile>(file.readText())
        }.getOrNull() ?: return emptyMap()

        return ProviderId.entries.mapNotNull { provider ->
            val ids = cached.byProvider[provider.name].orEmpty().filter { it.isNotBlank() }
            if (ids.isEmpty()) return@mapNotNull null
            provider to ids.map { ModelCatalog.remote(provider, it) }
        }.toMap()
    }

    fun save(models: Map<ProviderId, List<ModelRef>>) {
        val payload = ModelCacheFile(
            byProvider = models.entries.associate { (provider, refs) ->
                provider.name to refs.map { it.id }
            },
            fetchedAt = models.keys.associate { it.name to System.currentTimeMillis() },
        )
        val temp = File(file.parentFile, "models.json.tmp")
        runCatching {
            temp.writeText(json.encodeToString(payload))
            if (!temp.renameTo(file)) {
                file.writeText(temp.readText())
                temp.delete()
            }
        }.onFailure { temp.delete() }
    }

    companion object {
        /** Curated labels win; otherwise strip the provider's noise from the id. */
        fun labelFor(provider: ProviderId, id: String): String = ModelCatalog.labelFor(provider, id)
    }
}
