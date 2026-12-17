package com.agelectronica.doctor4assistant.data.remote

import com.agelectronica.doctor4assistant.data.local.config.AiConfig
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

sealed class NimStreamEvent {
    data class Token(val text: String) : NimStreamEvent()
    data object Completed : NimStreamEvent()
    data class Error(val message: String) : NimStreamEvent()
}

@Singleton
class NvidiaNimClient @Inject constructor() {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var activeEventSource: EventSource? = null

    fun cancelActiveStream() {
        activeEventSource?.cancel()
        activeEventSource = null
    }

    fun streamChat(
        config: AiConfig,
        messages: List<ChatMessageDto>
    ): Flow<NimStreamEvent> = callbackFlow {
        cancelActiveStream()

        val models = (listOf(config.activeModel) + config.availableModels).distinct()

        fun start(index: Int) {
        val model = models[index]
        val payload = ChatCompletionRequest(
            model = model,
            messages = messages,
            temperature = config.temperature,
            maxTokens = config.maxTokens,
            stream = config.stream,
            // Sin razonamiento: responde antes y no agota max_tokens
            chatTemplateKwargs = if ("nemotron-3" in model) {
                mapOf("enable_thinking" to false)
            } else null
        )

        val body = json.encodeToString(payload)
            .toRequestBody("application/json; charset=utf-8".toMediaType())

        val request = Request.Builder()
            .url(config.endpointUrl)
            .addHeader("Authorization", "Bearer ${config.apiKey}")
            .addHeader("Accept", "text/event-stream")
            .addHeader("Content-Type", "application/json")
            .post(body)
            .build()

        val listener = object : EventSourceListener() {
            override fun onEvent(
                eventSource: EventSource,
                id: String?,
                type: String?,
                data: String
            ) {
                if (data == "[DONE]") {
                    trySend(NimStreamEvent.Completed)
                    close()
                    return
                }
                runCatching {
                    val chunk = json.decodeFromString<ChatCompletionChunk>(data)
                    val delta = chunk.choices.firstOrNull()?.delta?.content
                        ?: chunk.choices.firstOrNull()?.message?.content
                    if (!delta.isNullOrEmpty()) {
                        trySend(NimStreamEvent.Token(delta))
                    }
                }
            }

            override fun onClosed(eventSource: EventSource) {
                trySend(NimStreamEvent.Completed)
                close()
            }

            override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                val code = response?.code
                if ((code == 404 || code == 410) && index + 1 < models.size && !isClosedForSend) {
                    start(index + 1)
                    return
                }
                val msg = when {
                    code == 401 -> "Error de autenticación con NVIDIA NIM (API Key inválida)."
                    code == 429 -> "Límite temporal de peticiones en NVIDIA NIM. Intenta de nuevo en unos segundos."
                    code == 404 || code == 410 -> "Ningún modelo configurado está disponible en NVIDIA NIM ($code)."
                    code != null -> "Error HTTP $code al consultar NVIDIA NIM."
                    t != null -> "Sin conexión a NVIDIA NIM: ${t.localizedMessage ?: "error de red"}"
                    else -> "Error desconocido de conexión con NVIDIA NIM."
                }
                trySend(NimStreamEvent.Error(msg))
                close()
            }
        }

        activeEventSource = EventSources.createFactory(client).newEventSource(request, listener)
        }

        start(0)

        awaitClose {
            cancelActiveStream()
        }
    }
}
