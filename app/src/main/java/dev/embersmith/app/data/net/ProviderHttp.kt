package dev.embersmith.app.data.net

import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

const val USER_AGENT = "Embersmith/0.3.2 (Android)"

val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

object Http {
    val json: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .build()
}

/** Turns raw SSE lines into `data:` payloads, one per event. */
object SseFraming {
    fun dataPayloads(lines: Sequence<String>): Sequence<String> = sequence {
        val data = StringBuilder()
        for (line in lines) {
            when {
                line.isEmpty() -> {
                    if (data.isNotEmpty()) {
                        yield(data.toString())
                        data.clear()
                    }
                }

                line.startsWith("data:") -> {
                    if (data.isNotEmpty()) data.append('\n')
                    data.append(line.removePrefix("data:").removePrefix(" "))
                }

                // Comments (`:`), `event:`, `id:` and `retry:` carry nothing we use.
                else -> Unit
            }
        }
        if (data.isNotEmpty()) yield(data.toString())
    }
}

/**
 * One HTTP transport for every provider. Streaming calls have no read timeout, validation
 * calls get a short one, and every non-2xx answer becomes a [ProviderException] with a
 * message that is safe to show.
 */
class ProviderHttp(private val base: OkHttpClient = Http.client) {

    private val streamingClient: OkHttpClient = base.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val shortClient: OkHttpClient = base.newBuilder()
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    fun stream(request: Request): Flow<String> = channelFlow {
        val call = streamingClient.newCall(request)

        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (call.isCanceled()) return
                close(transportError(e))
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { answer ->
                    if (!answer.isSuccessful) {
                        close(answer.providerError())
                        return
                    }
                    val body = answer.body
                    if (body == null) {
                        close(
                            ProviderException(
                                ProviderErrorKind.BadResponse,
                                "Provider sent an empty response",
                            ),
                        )
                        return
                    }

                    try {
                        val lines = generateSequence { body.source().readUtf8Line() }
                        for (payload in SseFraming.dataPayloads(lines)) {
                            // Blocks the OkHttp callback thread if the buffer is full, and
                            // fails once the collector is gone; awaitClose then cancels.
                            if (trySendBlocking(payload).isFailure) return
                        }
                        close()
                    } catch (io: IOException) {
                        if (call.isCanceled()) return
                        close(transportError(io))
                    }
                }
            }
        })

        // Runs on Stop, when the screen leaves, or when a new session replaces this one.
        // Cancelling the call unblocks a read that is stuck on a silent server.
        awaitClose { call.cancel() }
    }.buffer(Channel.UNLIMITED)

    /** Succeeds for any 2xx; otherwise throws a mapped [ProviderException]. */
    suspend fun check(request: Request) {
        withContext(Dispatchers.IO) {
            shortClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw response.providerError()
            }
        }
    }

    /** Returns a short 2xx body; used for model lists. Fails like [check]. */
    suspend fun body(request: Request): String = withContext(Dispatchers.IO) {
        shortClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw response.providerError()
            response.body?.string().orEmpty()
        }
    }
}

private fun Response.providerError(): ProviderException {
    // Read a bounded slice of the error body: enough for a reason and a retry hint.
    val raw = runCatching { body?.string()?.take(16_384) }.getOrNull()
    val parsed = ProviderErrorParser.parse(
        status = code,
        retryAfterHeader = header("Retry-After"),
        body = raw,
    )
    return ProviderException(parsed.kind, parsed.message, null, parsed.retryAfterMs, code)
}

/** Keep the cause for debugging, but never show a raw IOException message: it can carry the URL. */
private fun transportError(io: IOException): ProviderException {
    val kind = if (io is InterruptedIOException) {
        ProviderErrorKind.Server
    } else {
        ProviderErrorKind.Network
    }
    return ProviderException(kind, messageFor(kind), io)
}

fun messageFor(kind: ProviderErrorKind): String = when (kind) {
    ProviderErrorKind.Auth -> "The provider rejected the key"
    ProviderErrorKind.NotFound -> "That model is no longer available"
    ProviderErrorKind.RateLimit -> "Rate limit reached"
    ProviderErrorKind.Quota -> "This key is out of quota or credits"
    ProviderErrorKind.TooLong -> "This conversation is too long for the model"
    ProviderErrorKind.Server -> "The provider is not answering"
    ProviderErrorKind.Network -> "No connection"
    ProviderErrorKind.BadResponse -> "The provider rejected the request"
}

enum class ProviderErrorKind { Auth, NotFound, RateLimit, Quota, TooLong, Server, Network, BadResponse }

class ProviderException(
    val kind: ProviderErrorKind,
    override val message: String = messageFor(kind),
    cause: Throwable? = null,
    val retryAfterMs: Long? = null,
    val status: Int? = null,
) : Exception(message, cause)
