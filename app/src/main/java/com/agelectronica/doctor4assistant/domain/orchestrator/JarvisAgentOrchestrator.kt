package com.agelectronica.doctor4assistant.domain.orchestrator

import com.agelectronica.doctor4assistant.data.local.config.ConfigRepository
import com.agelectronica.doctor4assistant.data.local.db.CatalogDatabaseHelper
import com.agelectronica.doctor4assistant.data.local.knowledge.InstitutionalContextLoader
import com.agelectronica.doctor4assistant.data.remote.ChatMessageDto
import com.agelectronica.doctor4assistant.data.remote.NimStreamEvent
import com.agelectronica.doctor4assistant.data.remote.NvidiaNimClient
import com.agelectronica.doctor4assistant.domain.model.AgentPhase
import com.agelectronica.doctor4assistant.domain.model.ChatTurn
import com.agelectronica.doctor4assistant.domain.model.ProductRecord\r\nimport com.agelectronica.doctor4assistant.domain.model.ProductValidationStatus\r\nimport com.agelectronica.doctor4assistant.domain.model.RobotEmotion
import com.agelectronica.doctor4assistant.domain.search.HybridProductSearchUseCase
import com.agelectronica.doctor4assistant.robot.RobotHardwareController
import com.agelectronica.doctor4assistant.voice.SpeechInputManager
import com.agelectronica.doctor4assistant.voice.SpeechOutputManager
import com.agelectronica.doctor4assistant.voice.TechnicalSpeechFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class AssistantUiState(
    val phase: AgentPhase = AgentPhase.IDLE,
    val emotion: RobotEmotion = RobotEmotion.NEUTRAL,
    val turns: List<ChatTurn> = emptyList(),
    val activeProducts: List<ProductRecord> = emptyList(),\r\n    val productValidationStatus: ProductValidationStatus = ProductValidationStatus.NOT_FOUND,\r\n    val partialTranscript: String = "",
    val sttAvailable: Boolean = true,
    val sttHint: String = "",
    val indexedProductsCount: Int = 0,
    val activeModel: String = "",
    val errorBanner: String? = null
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

    private val _uiState = MutableStateFlow(
        AssistantUiState(
            sttAvailable = speechIn.isSttAvailable,
            activeModel = configRepository.aiConfig.value.activeModel,
            turns = listOf(
                ChatTurn(
                    isUser = false,
                    text = "Hola, soy Tero, el asistente de AG ElectrÃ³nica. PregÃºntame por componentes, nÃºmeros de parte o soluciones de Edge AI. Prometo no juzgar ese proyecto que \"solo necesita una resistencia mÃ¡s\"."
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
            // No reabrir el micrÃ³fono mientras la respuesta sigue llegando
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
            }
        )
    }

    /**
     * Barge-in inmediato: corta TTS, cancela stream HTTP de NIM y reactiva escucha.
     */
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
        // Corrige cÃ³mo el dictado suele escribir "NVIDIA Jetson"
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
                )
            )
        }
        setPhase(AgentPhase.THINKING, RobotEmotion.THINKING)

        activeQueryJob = scope.launch {
            val searchResult = hybridSearch.search(query, limit = 5)\r\n            val matchedProducts = searchResult.products\r\n            _uiState.update { it.copy(\r\n                activeProducts = matchedProducts,\r\n                productValidationStatus = searchResult.status\r\n            )}

            val catalogContext = if (matchedProducts.isEmpty()) {
                ""
            } else {
                matchedProducts.joinToString("\n") { p ->
                    "- NUM_PARTE: ${p.numParte} | PARTE: ${p.parte} | DESCRIPCIÃ“N: ${p.ces}"
                }
            }

            val aiCfg = configRepository.aiConfig.value
            val sucursalCfg = configRepository.sucursalConfig.value
            'val productExistenceNote = when (searchResult.status) {
                ProductValidationStatus.NOT_FOUND ->
                    "\\n\\nIMPORTANTE: No se encontró ningún producto que coincida con '$query' en el catálogo de AG Electrónica. Responde con honestidad que no lo comercializan y sugiere revisar el catálogo en https://agelectronica.com/"
                else -> ""
            }

            val systemPrompt = contextLoader.buildSystemPrompt(query, sucursalCfg, catalogContext) + productExistenceNote'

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

            fun finishTurn(finalText: String) {
                done = true
                updateAssistantTurn(
                    assistantTurnId,
                    TechnicalSpeechFormatter.cleanForDisplay(TechnicalSpeechFormatter.sanitizeIdentity(finalText)),
                    matchedProducts,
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

                        updateAssistantTurn(assistantTurnId, TechnicalSpeechFormatter.cleanForDisplay(TechnicalSpeechFormatter.sanitizeIdentity(fullBuffer.toString())), matchedProducts, isStreaming = true)

                        val buffered = sentenceBuffer.toString()
                        // Un punto solo cierra frase si va seguido de espacio (no corta "3.5" ni "agelectronica.com")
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
                            // Tope: Tero no da discursos (mÃ¡x. 4 frases)
                            if (spokenSentences >= 4) {
                                nimClient.cancelActiveStream()
                                finishTurn(spokenText.toString())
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
                        val finalText = fullBuffer.toString().ifBlank {
                            if (matchedProducts.isNotEmpty()) {
                                "EncontrÃ© ${matchedProducts.size} coincidencias en nuestro catÃ¡logo local. Puedes revisar los cÃ³digos en pantalla."
                            } else {
                                "No recibÃ­ respuesta del modelo. Por favor intenta nuevamente."
                            }
                        }
                        finishTurn(finalText)
                    }

                    is NimStreamEvent.Error -> {
                        if (done) return@collect
                        val fallbackMsg = if (matchedProducts.isNotEmpty()) {
                            "Tengo un pequeÃ±o problema para conectarme, pero encontrÃ© ${matchedProducts.size} opciones en el catÃ¡logo que puedes revisar en pantalla."
                        } else {
                            event.message
                        }
                        updateAssistantTurn(assistantTurnId, fallbackMsg, matchedProducts, isStreaming = false)
                        _uiState.update { it.copy(errorBanner = event.message) }
                        speechOut.speakQueued(fallbackMsg)
                        setPhase(AgentPhase.ERROR, RobotEmotion.NEUTRAL)
                    }
                }
            }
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
    }
}

