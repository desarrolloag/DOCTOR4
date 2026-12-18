package com.agelectronica.doctor4assistant.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SpeechInputManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var isListeningActive = false

    val isSttAvailable: Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _statusHint = MutableStateFlow(
        if (isSttAvailable) "Micrófono listo (es-MX)"
        else "Sin servicio STT de Google en esta ROM; usa el teclado en pantalla"
    )
    val statusHint: StateFlow<String> = _statusHint.asStateFlow()

    private var onFinalResult: ((String) -> Unit)? = null
    private var onAutoRestart: (() -> Unit)? = null

    fun startListening(
        onResult: (String) -> Unit,
        onSilenceRetry: () -> Unit
    ) {
        if (!isSttAvailable) {
            _isListening.value = false
            return
        }
        onFinalResult = onResult
        onAutoRestart = onSilenceRetry

        mainHandler.post {
            runCatching {
                if (speechRecognizer == null) {
                    speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                        setRecognitionListener(createListener())
                    }
                }
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "es-MX")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    if (android.os.Build.VERSION.SDK_INT >= 33) {
                        putStringArrayListExtra(
                            "android.speech.extra.BIAS_STRINGS",
                            arrayListOf("NVIDIA Jetson", "Jetson Orin Nano", "Jetson Nano", "Raspberry Pi", "Arduino", "ESP32", "Tero")
                        )
                    }
                }
                _partialText.value = ""
                isListeningActive = true
                _isListening.value = true
                _statusHint.value = "Escuchando en español (es-MX)..."
                speechRecognizer?.startListening(intent)
            }.onFailure {
                isListeningActive = false
                _isListening.value = false
                _statusHint.value = "Error al iniciar micrófono: ${it.localizedMessage}"
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            isListeningActive = false
            _isListening.value = false
            _partialText.value = ""
            runCatching { speechRecognizer?.stopListening() }
            runCatching { speechRecognizer?.cancel() }
        }
    }

    fun release() {
        mainHandler.post {
            isListeningActive = false
            _isListening.value = false
            runCatching { speechRecognizer?.destroy() }
            speechRecognizer = null
        }
    }

    private fun createListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _statusHint.value = "Te escucho..."
        }

        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            _isListening.value = false
        }

        override fun onError(error: Int) {
            val wasActive = isListeningActive
            isListeningActive = false
            _isListening.value = false
            _partialText.value = ""

            if (wasActive && (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
                _statusHint.value = "Esperando voz..."
                mainHandler.postDelayed({ onAutoRestart?.invoke() }, 350L)
            } else if (error != SpeechRecognizer.ERROR_CLIENT) {
                _statusHint.value = "STT código $error (puedes escribir o reintentar)"
            }
        }

        override fun onResults(results: Bundle?) {
            isListeningActive = false
            _isListening.value = false
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = matches?.firstOrNull()?.trim().orEmpty()
            _partialText.value = ""
            if (text.isNotEmpty()) {
                onFinalResult?.invoke(text)
            } else {
                mainHandler.postDelayed({ onAutoRestart?.invoke() }, 300L)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotEmpty()) {
                _partialText.value = partial
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
