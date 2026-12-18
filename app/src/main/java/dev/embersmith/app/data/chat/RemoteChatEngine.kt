package dev.embersmith.app.data.chat

import dev.embersmith.app.data.keys.KeyVault
import dev.embersmith.app.data.model.ChatEvent
import dev.embersmith.app.data.model.ChatRequest
import dev.embersmith.app.data.model.ProviderId
import dev.embersmith.app.data.net.ProviderErrorKind
import dev.embersmith.app.data.net.ProviderException
import dev.embersmith.app.data.provider.LlmChunk
import dev.embersmith.app.data.provider.LlmClient
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow

/**
 * Sends a turn to the provider the model belongs to and re-emits it as chat events.
 * Every failure becomes one actionable [ChatEvent.Failed].
 */
class RemoteChatEngine(
    private val clients: Map<ProviderId, LlmClient>,
    private val vault: KeyVault,
) : ChatEngine {

    override fun stream(request: ChatRequest): Flow<ChatEvent> = flow {
        val provider = request.model.provider
        val credential = vault.get(provider)
            ?: throw ProviderException(
                ProviderErrorKind.Auth,
                "Add a key for ${provider.label} in Settings",
            )
        val client = clients[provider]
            ?: throw ProviderException(ProviderErrorKind.BadResponse, "Provider not supported")

        client.stream(credential, request).collect { chunk ->
            when (chunk) {
                is LlmChunk.Text -> emit(ChatEvent.Delta(chunk.text))
                is LlmChunk.Usage -> emit(ChatEvent.Usage(chunk.usage))
            }
        }
        emit(ChatEvent.Done)
    }.catch { error ->
        emit(failureFor(error))
    }

    private fun failureFor(error: Throwable): ChatEvent.Failed = when (error) {
        is ProviderException -> ChatEvent.Failed(error.message, error.kind, error.retryAfterMs)
        is IOException -> ChatEvent.Failed(
            "No connection",
            ProviderErrorKind.Network,
        )

        else -> ChatEvent.Failed(
            "Request failed",
            ProviderErrorKind.BadResponse,
        )
    }
}
