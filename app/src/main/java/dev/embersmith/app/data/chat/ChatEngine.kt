package dev.embersmith.app.data.chat

import dev.embersmith.app.data.model.ChatEvent
import dev.embersmith.app.data.model.ChatRequest
import kotlinx.coroutines.flow.Flow

/**
 * Streams one assistant reply. Implementations are per provider (Gemini, Workers AI,
 * an OpenAI-compatible client for NIM) and must cancel cleanly when the collector stops.
 */
interface ChatEngine {
    fun stream(request: ChatRequest): Flow<ChatEvent>
}
