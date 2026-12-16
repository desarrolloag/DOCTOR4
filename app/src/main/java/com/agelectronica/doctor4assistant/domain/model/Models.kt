package com.agelectronica.doctor4assistant.domain.model

enum class AgentPhase {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    ERROR
}

enum class RobotEmotion {
    NEUTRAL,
    LISTENING,
    THINKING,
    HAPPY,
    SPEAKING
}

data class ProductRecord(
    val id: Long,
    val numParte: String,
    val parte: String,
    val ces: String,
    val matchSource: String,
    val score: Double = 0.0
) {
    val catalogUrl: String
        get() = "https://agelectronica.com/detalle?busca=${java.net.URLEncoder.encode(numParte, "UTF-8")}"
}

data class ChatTurn(
    val id: Long = System.nanoTime(),
    val isUser: Boolean,
    val text: String,
    val products: List<ProductRecord> = emptyList(),
    val isStreaming: Boolean = false
)
