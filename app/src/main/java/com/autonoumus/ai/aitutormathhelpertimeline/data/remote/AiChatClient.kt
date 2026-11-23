package com.autonoumus.ai.aitutormathhelpertimeline.data.remote

import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.AnswerEvent
import com.autonoumus.ai.aitutormathhelpertimeline.domain.model.AnswerSource
import com.autonoumus.ai.aitutormathhelpertimeline.BuildConfig
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Streams an answer from POST /v1/chat. Collect the flow in a ViewModel:
 * append [AnswerEvent.Delta] text as it arrives; the flow ends after Done or Error.
 * Cancelling the collector stops the request.
 */
@Singleton
class AiChatClient @Inject constructor(
    private val client: OkHttpClient,
    private val json: Json,
) {
    private val url = BuildConfig.BACKEND_BASE_URL.trimEnd('/') + "/v1/chat"
    private val jsonType = "application/json".toMediaType()

    fun chat(request: ChatRequest): Flow<AnswerEvent> = callbackFlow {
        val body = json.encodeToString(ChatRequest.serializer(), request).toRequestBody(jsonType)
        val httpRequest = Request.Builder()
            .url(url)
            .header("Accept", "text/event-stream")
            .post(body)
            .build()

        val listener = object : EventSourceListener() {
            override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                val event = parse(data) ?: return
                trySend(event)
                if (event is AnswerEvent.Done || event is AnswerEvent.Error) close()
            }

            override fun onClosed(eventSource: EventSource) {
                close()
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                val event = if (response != null && !response.isSuccessful) {
                    errorFrom(response)
                } else {
                    AnswerEvent.Error("network", "No internet connection. Please try again.")
                }
                trySend(event)
                close()
            }
        }

        val source = EventSources.createFactory(client).newEventSource(httpRequest, listener)
        awaitClose { source.cancel() }
    }

    private fun parse(data: String): AnswerEvent? {
        val dto = runCatching { json.decodeFromString(StreamEventDto.serializer(), data) }.getOrNull() ?: return null
        return when (dto.type) {
            "meta" -> AnswerEvent.Started(dto.provider.orEmpty(), dto.model.orEmpty(), dto.used ?: 0, dto.limit ?: 0)
            "sources" -> AnswerEvent.Sources(dto.items.orEmpty().map { AnswerSource(it.title, it.url) })
            "delta" -> dto.text?.let { AnswerEvent.Delta(it) }
            "done" -> AnswerEvent.Done(dto.finish ?: "STOP")
            "error" -> AnswerEvent.Error(dto.code ?: "server", dto.message ?: "Something went wrong.")
            else -> null
        }
    }

    private fun errorFrom(response: Response): AnswerEvent.Error {
        val dto = runCatching {
            json.decodeFromString(ErrorDto.serializer(), response.body?.string().orEmpty())
        }.getOrNull()
        val code = dto?.error ?: when (response.code) {
            401 -> "unauthorized"
            429 -> "limit_reached"
            else -> "server"
        }
        val message = when (code) {
            "limit_reached" -> "You've used today's free questions."
            "unauthorized" -> "Please restart the app and try again."
            else -> dto?.message ?: "Something went wrong. Please try again."
        }
        return AnswerEvent.Error(code, message, dto?.resetAt)
    }
}
