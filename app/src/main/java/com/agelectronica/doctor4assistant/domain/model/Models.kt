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

enum class ProductValidationStatus {
    EXACT_MATCH,
    PREFIX_MATCH,
    FUZZY_MATCH,
    FTS5_MATCH,
    NOT_FOUND
}

data class ProductRecord(
    val id: Long,
    val numParte: String,
    val parte: String,
    val ces: String,
    val categoria: String = "",
    val subcategoria: String = "",
    val marca: String = "",
    val tags: String = "",
    val urlProducto: String = "",
    val matchSource: String,
    val validationStatus: ProductValidationStatus = ProductValidationStatus.NOT_FOUND,
    val score: Double = 0.0
) {
    val catalogUrl: String
        get() = urlProducto.takeIf { it.isNotEmpty() }
            ?: "https://agelectronica.com/detalle?busca=${java.net.URLEncoder.encode(numParte, "UTF-8")}"

    val displayName: String
        get() = parte.takeIf { it.isNotEmpty() } ?: numParte
}

data class ChatTurn(
    val id: Long = System.nanoTime(),
    val isUser: Boolean,
    val text: String,
    val products: List<ProductRecord> = emptyList(),
    val isStreaming: Boolean = false
)
