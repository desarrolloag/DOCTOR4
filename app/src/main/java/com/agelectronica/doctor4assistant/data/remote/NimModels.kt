package com.agelectronica.doctor4assistant.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ChatMessageDto(
    val role: String,
    val content: String
)

@Serializable
data class ChatCompletionRequest(
    val model: String,
    val messages: List<ChatMessageDto>,
    val temperature: Double = 0.25,
    @SerialName("max_tokens")
    val maxTokens: Int = 650,
    val stream: Boolean = true,
    @SerialName("chat_template_kwargs")
    val chatTemplateKwargs: Map<String, Boolean>? = null
)

@Serializable
data class ChatCompletionChunk(
    val choices: List<ChunkChoice> = emptyList()
)

@Serializable
data class ChunkChoice(
    val delta: DeltaContent? = null,
    val message: ChatMessageDto? = null
)

@Serializable
data class DeltaContent(
    val content: String? = null
)
