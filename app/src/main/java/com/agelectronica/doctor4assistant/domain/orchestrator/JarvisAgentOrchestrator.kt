package com.agelectronica.doctor4assistant.domain.orchestrator

import com.agelectronica.doctor4assistant.data.local.config.ConfigRepository
import com.agelectronica.doctor4assistant.data.local.db.CatalogDatabaseHelper
import com.agelectronica.doctor4assistant.data.local.knowledge.InstitutionalContextLoader
import com.agelectronica.doctor4assistant.data.remote.ChatMessageDto
import com.agelectronica.doctor4assistant.data.remote.NimStreamEvent
import com.agelectronica.doctor4assistant.data.remote.NvidiaNimClient
import com.agelectronica.doctor4assistant.domain.model.AgentPhase
import com.agelectronica.doctor4assistant.domain.model.ChatTurn
import com.agelectronica.doctor4assistant.domain.model.ProductRecord
import com.agelectronica.doctor4assistant.domain.model.ProductValidationStatus
import com.agelectronica.doctor4assistant.domain.model.RobotEmotion
import com.agelectronica.doctor4assistant.domain.search.HybridProductSearchUseCase
import com.agelectronica.doctor4assistant.robot.RobotHardwareController
import com.agelectronica.doctor4assistant.voice.SpeechInputManager
import com.agelectronica.doctor4assistant.voice.SpeechOutputManager
import com.agelectronica.doctor4assistant.voice.TechnicalSpeechFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializable
import javax.inject.Inject
import javax.inject.Singleton

data class AssistantUiState(
    val phase: AgentPhase = AgentPhase.IDLE,
    val emotion: RobotEmotion = RobotEmotion.NEUTRAL,
    val turns: List<ChatTurn> = emptyList(),
    val activeProducts: List<ProductRecord> = emptyList(),
    val productValidationStatus: ProductValidationStatus = ProductValidationStatus.NOT_FOUND,
    val partialTranscript: String = "",
    val sttAvailable: Boolean = true,
    val sttHint: String = "",
    val indexedProductsCount: Int = 0,
    val activeModel: String = "",
    val errorBanner: String? = null,
    val sessionResetNeeded: Boolean = false
)

@Serializable
data class AgentResponse(
    val textoVoz: String = "",
    val skusMostrar: List<String> = emptyList()
)

@Singleton
class JarvisAgentOrchestrator @Inject constructor(
    private val configRepository: ConfigRepository,
    private val dbHelper: CatalogDatabaseHelper,
    private val hybridSearch: HybridProductSearchUseCase,
    private val contextLoader: InstitutionalContextLoader,
    private val nimClient: NvidiaNimClient,
    private val speechIn: SpeechInputManager,
    private val speechOut: SpeechOutputManager,
    private val robotHardware: RobotHardwareController
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var activeQueryJob: Job? = null
    private var inactivityJob: Job? = null

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private val _uiState = MutableStateFlow(
        AssistantUiState(
            sttAvailable = speechIn.isSttAvailable,
            activeModel = configRepository.aiConfig.value.activeModel,
            turns = listOf(
                ChatTurn(
                    isUser = false,
                    text = "Hola, soy Tero, el asistente de AG Electrónica. Pregúntame por componentes, números de parte o soluciones de Edge AI. Prometo no juzgar ese proyecto que \"solo necesita una resistencia más\"."
                )
            )
        )
    )
    val uiState: StateFlow<AssistantUiState> = _uiState.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            val count = dbHelper.getRecordCount()
            _uiState.update { it.copy(indexedProductsCount = count) }
        }
        scope.launch {
            speechIn.partialText.collect { partial ->
                _uiState.update { it.copy(partialTranscript = partial) }
            }
        }
        scope.launch {
            speechIn.statusHint.collect { hint ->
                _uiState.update { it.copy(sttHint = hint) }
            }
        }
        scope.launch {
            configRepository.aiConfig.collect { cfg ->
                _uiState.update { it.copy(activeModel = cfg.activeModel) }
            }
        }
        speechOut.setOnQueueDrainedListener {
            if (_uiState.value.phase == AgentPhase.SPEAKING &&
                _uiState.value.turns.lastOrNull()?.isStreaming != true
            ) {
                // Pausa de 500ms para evitar eco de la bocina antes de abrir micrófono
                scope.launch {
                    delay(500)
                    if (_uiState.value.phase == AgentPhase.SPEAKING &&
                        _uiState.value.turns.lastOrNull()?.isStreaming != true
                    ) {
                        if (configRepository.aiConfig.value.continuousListeningDefault && speechIn.isSttAvailable) {
                            startListening()
                        } else {
                            setPhase(AgentPhase.IDLE, RobotEmotion.NEUTRAL)
                        }
                    }
                }
            }
        }
    }

    fun startListening() {
        if (!speechIn.isSttAvailable) {
            setPhase(AgentPhase.IDLE, RobotEmotion.NEUTRAL)
            return
        }
        speechOut.stop()
        setPhase(AgentPhase.LISTENING, RobotEmotion.LISTENING)
        speechIn.startListening(
            onResult = { spoken -> submitUserQuery(spoken) },
            onSilenceRetry = {
                if (_uiState.value.phase == AgentPhase.LISTENING &&
                    configRepository.aiConfig.value.continuousListeningDefault
                ) {
                    startListening()
                }
            },
            onTimeout = {
                // Timeout de 8 segundos: volver a IDLE sin capturar ruido ambiental
                setPhase(AgentPhase.IDLE, RobotEmotion.NEUTRAL)
            }
        )
        // Programar reinicio automático tras 60s de inactividad
        scheduleInactivityReset()
    }

    fun interruptAndListen() {
        activeQueryJob?.cancel()
        nimClient.cancelActiveStream()
        speechOut.stop()
        robotHardware.stopAllMotion()
        if (speechIn.isSttAvailable) {
            startListening()
        } else {
            setPhase(AgentPhase.IDLE, RobotEmotion.NEUTRAL)
        }
    }

    fun submitUserQuery(rawQuery: String) {
        val query = TechnicalSpeechFormatter.fixDictation(rawQuery.trim())
        if (query.isEmpty()) return

        activeQueryJob?.cancel()
        nimClient.cancelActiveStream()
        speechIn.stopListening()
        speechOut.stop()

        val userTurn = ChatTurn(isUser = true, text = query)
        val assistantTurnId = System.nanoTime()

        _uiState.update { state ->
            state.copy(
                errorBanner = null,
                partialTranscript = "",
                turns = state.turns.takeLast(10) + userTurn + ChatTurn(
                    id = assistantTurnId,
                    isUser = false,
                    text = "",
                    isStreaming = true
                ),
                sessionResetNeeded = false
            )
        }
        setPhase(AgentPhase.THINKING, RobotEmotion.THINKING)

        activeQueryJob = scope.launch {
            val searchResult = hybridSearch.search(query, limit = 5)
            val allMatchedProducts = searchResult.products

            val catalogContext = if (allMatchedProducts.isEmpty()) {
                "No se encontraron productos relevantes en el catálogo."
            } else {
                allMatchedProducts.joinToString("\n") { p ->
                    "- NUM_PARTE: ${p.numParte} | MARCA: ${p.marca} | CATEGORIA: ${p.categoria} | PARTE: ${p.displayName} | CES: ${p.ces}"
                }
            }

            val aiCfg = configRepository.aiConfig.value
            val sucursalCfg = configRepository.sucursalConfig.value

            val productExistenceNote = when (searchResult.status) {
                ProductValidationStatus.NOT_FOUND ->
                    "\n\nIMPORTANTE: No se encontró ningún producto que coincida con '$query' en el catálogo de AG Electrónica. Responde con honestidad que no lo comercializan y sugiere revisar el catálogo en https://agelectronica.com/"
                else -> ""
            }

            val systemPrompt = """
            Eres TERO, asistente conversacional de AG Electrónica S.A.P.I. de C.V.
            REGLAS ESTRICTAS:
            1. Usa ÚNICAMENTE productos del catálogo local proporcionado abajo.
            2. Responde con un JSON válido con EXACTAMENTE estos dos campos:
               - "textoVoz": respuesta corta de máximo 2 oraciones, tono vendedor, español de México.
               - "skusMostrar": arreglo de 1 a 3 NUM_PARTE exactos que existan en el catálogo y que quieras recomendar.
            3. Si no hay productos relevantes: textoVoz dice honestamente que no lo comercializan, skusMostrar vacío [].
            4. NO inventes productos. NO digas "no vendemos" si el catálogo sí lo tiene.
            5. NO uses introducciones largas. Ve directo al punto.
            6. Los detalles técnicos van en la tarjeta de pantalla, no los recites por voz.

            Consulta del usuario: $query
            Productos del catálogo relevante:
            $catalogContext
            $productExistenceNote

            Responde SOLO con el JSON, sin texto adicional antes o después.
            """.trimIndent()

            val historyMessages = _uiState.value.turns
                .dropLast(1)
                .takeLast(6)
                .map { ChatMessageDto(role = if (it.isUser) "user" else "assistant", content = it.text) }

            val messages = listOf(ChatMessageDto(role = "system", content = systemPrompt)) + historyMessages

            val fullBuffer = StringBuilder()
            val sentenceBuffer = StringBuilder()
            val spokenText = StringBuilder()
            var spokenSentences = 0
            var done = false

            fun finishTurn(finalText: String, productsToShow: List<ProductRecord>) {
                done = true
                updateAssistantTurn(
                    assistantTurnId,
                    TechnicalSpeechFormatter.cleanForDisplay(TechnicalSpeechFormatter.sanitizeIdentity(finalText)),
                    productsToShow,
                    isStreaming = false
                )
                if (!speechOut.isSpeaking.value) {
                    if (aiCfg.continuousListeningDefault && speechIn.isSttAvailable) {
                        startListening()
                    } else {
                        setPhase(AgentPhase.IDLE, RobotEmotion.HAPPY)
                    }
                }
            }

            nimClient.streamChat(aiCfg, messages).collect { event ->
                when (event) {
                    is NimStreamEvent.Token -> {
                        if (done) return@collect
                        fullBuffer.append(event.text)
                        sentenceBuffer.append(event.text)

                        if (_uiState.value.phase == AgentPhase.THINKING) {
                            setPhase(AgentPhase.SPEAKING, RobotEmotion.SPEAKING)
                        }

                        updateAssistantTurn(assistantTurnId, TechnicalSpeechFormatter.cleanForDisplay(TechnicalSpeechFormatter.sanitizeIdentity(fullBuffer.toString())), allMatchedProducts, isStreaming = true)

                        val buffered = sentenceBuffer.toString()
                        val lastBoundary = buffered.indices.lastOrNull { k ->
                            val ch = buffered[k]
                            ch == '!' || ch == '?' || ch == '\n' ||
                                (ch == '.' && k + 1 < buffered.length && buffered[k + 1].isWhitespace())
                        } ?: -1
                        if (lastBoundary >= 18) {
                            val readySentence = buffered.substring(0, lastBoundary + 1).trim()
                            val remainder = buffered.substring(lastBoundary + 1)
                            sentenceBuffer.clear()
                            sentenceBuffer.append(remainder)
                            val safe = TechnicalSpeechFormatter.sanitizeIdentity(readySentence)
                            speechOut.speakQueued(safe)
                            spokenText.append(safe).append(' ')
                            spokenSentences++
                            if (spokenSentences >= 4) {
                                nimClient.cancelActiveStream()
                                finishTurn(spokenText.toString(), allMatchedProducts)
                                return@collect
                            }
                        }
                    }

                    is NimStreamEvent.Completed -> {
                        if (done) return@collect
                        val remaining = sentenceBuffer.toString().trim()
                        if (remaining.isNotEmpty()) {
                            speechOut.speakQueued(TechnicalSpeechFormatter.sanitizeIdentity(remaining))
                            sentenceBuffer.clear()
                        }

                        val rawResponse = fullBuffer.toString().trim()
                        val agentResponse = try {
                            json.decodeFromString<AgentResponse>(rawResponse)
                        } catch (e: Exception) {
                            AgentResponse(
                                textoVoz = rawResponse.take(500),
                                skusMostrar = allMatchedProducts.map { it.numParte }
                            )
                        }

                        val finalText = if (agentResponse.textoVoz.isNotBlank()) {
                            agentResponse.textoVoz
                        } else {
                            if (allMatchedProducts.isNotEmpty()) {
                                "Encontré ${allMatchedProducts.size} coincidencias en nuestro catálogo. Puedes revisar los códigos en pantalla."
                            } else {
                                "No recibí respuesta del modelo. Por favor intenta nuevamente."
                            }
                        }

                        val productsToShow = if (agentResponse.skusMostrar.isNotEmpty()) {
                            val skusSet = agentResponse.skusMostrar.toSet()
                            allMatchedProducts.filter { it.numParte in skusSet }
                        } else {
                            emptyList()
                        }

                        finishTurn(finalText, productsToShow)
                    }

                    is NimStreamEvent.Error -> {
                        if (done) return@collect
                        // FALLBACK OFFLINE: Si falla NVIDIA NIM, mostrar productos de SQLite local
                        val fallbackMsg = if (allMatchedProducts.isNotEmpty()) {
                            "Tengo un problema para conectarme al servidor, pero aquí tienes ${allMatchedProducts.size} opciones de nuestro catálogo local que puedes revisar en pantalla."
                        } else {
                            "Estoy teniendo problemas de conexión. Por favor intenta nuevamente en unos momentos o visita https://agelectronica.com/"
                        }
                        updateAssistantTurn(assistantTurnId, fallbackMsg, allMatchedProducts, isStreaming = false)
                        _uiState.update { it.copy(errorBanner = fallbackMsg) }
                        speechOut.speakQueued(fallbackMsg)
                        setPhase(AgentPhase.IDLE, RobotEmotion.NEUTRAL)
                    }
                }
            }
        }
    }

    private fun scheduleInactivityReset() {
        inactivityJob?.cancel()
        inactivityJob = scope.launch {
            delay(60000) // 60 segundos de inactividad
            resetSession()
        }
    }

    fun resetSession() {
        activeQueryJob?.cancel()
        nimClient.cancelActiveStream()
        speechOut.stop()
        speechIn.stopListening()
        inactivityJob?.cancel()

        _uiState.update { state ->
            state.copy(
                phase = AgentPhase.IDLE,
                emotion = RobotEmotion.NEUTRAL,
                turns = listOf(
                    ChatTurn(
                        isUser = false,
                        text = "Hola, soy Tero, el asistente de AG Electrónica. Pregúntame por componentes, números de parte o soluciones de Edge AI. Prometo no juzgar ese proyecto que \"solo necesita una resistencia más\"."
                    )
                ),
                activeProducts = emptyList(),
                productValidationStatus = ProductValidationStatus.NOT_FOUND,
                partialTranscript = "",
                errorBanner = null,
                sessionResetNeeded = false
            )
        }
        setPhase(AgentPhase.IDLE, RobotEmotion.NEUTRAL)
    }

    fun forceVolumeMax() {
        // Solicitar volumen al 90-100% al iniciar (se maneja en MainActivity vía AudioManager)
        scope.launch {
            robotHardware.onEmotionChanged(RobotEmotion.NEUTRAL)
        }
    }

    private fun updateAssistantTurn(
        turnId: Long,
        text: String,
        products: List<ProductRecord>,
        isStreaming: Boolean
    ) {
        _uiState.update { state ->
            state.copy(
                turns = state.turns.map { turn ->
                    if (turn.id == turnId) {
                        turn.copy(text = text, products = products, isStreaming = isStreaming)
                    } else {
                        turn
                    }
                }
            )
        }
    }

    private fun setPhase(phase: AgentPhase, emotion: RobotEmotion) {
        _uiState.update { it.copy(phase = phase, emotion = emotion) }
        robotHardware.onEmotionChanged(emotion)
    }

    fun shutdown() {
        activeQueryJob?.cancel()
        nimClient.cancelActiveStream()
        speechIn.release()
        speechOut.release()
        inactivityJob?.cancel()
    }
}
