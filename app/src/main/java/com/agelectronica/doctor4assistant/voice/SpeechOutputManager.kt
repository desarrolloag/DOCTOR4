package com.agelectronica.doctor4assistant.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SpeechOutputManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private var tts: TextToSpeech? = null
    private var isReady = false
    private val pendingUtterances = AtomicInteger(0)
    private var onQueueDrained: (() -> Unit)? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val mxLocale = Locale("es", "MX")
                val res = tts?.setLanguage(mxLocale)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale("es", "ES"))
                }
                tts?.setSpeechRate(1.02f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        if (pendingUtterances.decrementAndGet() <= 0) {
                            pendingUtterances.set(0)
                            _isSpeaking.value = false
                            onQueueDrained?.invoke()
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (pendingUtterances.decrementAndGet() <= 0) {
                            pendingUtterances.set(0)
                            _isSpeaking.value = false
                            onQueueDrained?.invoke()
                        }
                    }
                })
                isReady = true
            }
        }
    }

    fun setOnQueueDrainedListener(listener: () -> Unit) {
        onQueueDrained = listener
    }

    fun speakQueued(rawText: String) {
        if (!isReady) return
        val clean = TechnicalSpeechFormatter.formatForSpeech(rawText)
        if (clean.isBlank()) return

        pendingUtterances.incrementAndGet()
        _isSpeaking.value = true
        val params = Bundle()
        val id = UUID.randomUUID().toString()
        tts?.speak(clean, TextToSpeech.QUEUE_ADD, params, id)
    }

    fun stop() {
        pendingUtterances.set(0)
        _isSpeaking.value = false
        runCatching { tts?.stop() }
    }

    fun release() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        isReady = false
    }
}
