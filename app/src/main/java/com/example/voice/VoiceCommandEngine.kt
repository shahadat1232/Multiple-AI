package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.data.AgentId
import com.example.data.VoiceLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "VoiceCommandEngine"

data class VoiceStatus(
    val listening: Boolean = false,
    val wakeWordStandby: Boolean = false,
    val speaking: Boolean = false,
    val activeMicAgent: AgentId? = null,
    val speakingAgent: AgentId? = null,
    val rmsLevel: Float = 0f,
    val lastError: String? = null
)

/**
 * Integrated voice-first runtime combining local wake-word matching,
 * SpeechRecognizer input, and distinct per-agent TextToSpeech personalities.
 * Never exposes a separate manual STT/TTS workflow to the user.
 */
class VoiceCommandEngine(
    private val context: Context,
    private val onWakeWordDetected: (AgentId, String) -> Unit,
    private val onDirectCommand: (AgentId, String) -> Unit,
    private val onVoiceError: (String) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private var wakeWordsMap: Map<AgentId, String> = AgentId.entries.associateWith { it.defaultWakeWord }
    private var preferredLanguage: VoiceLanguage = VoiceLanguage.AUTO
    private var continuousModeRequested = false
    private var directTargetAgent: AgentId? = null
    private var destroyed = false

    private val _status = MutableStateFlow(VoiceStatus())
    val status: StateFlow<VoiceStatus> = _status.asStateFlow()

    init {
        mainHandler.post {
            initTts()
        }
    }

    private fun initTts() {
        tts = TextToSpeech(context.applicationContext) { result ->
            ttsReady = (result == TextToSpeech.SUCCESS)
            if (ttsReady) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post {
                            _status.value = _status.value.copy(speaking = true)
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post {
                            _status.value = _status.value.copy(speaking = false, speakingAgent = null)
                            if (continuousModeRequested && !destroyed) {
                                restartStandbySoon()
                            }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post {
                            _status.value = _status.value.copy(speaking = false, speakingAgent = null)
                        }
                    }
                })
            }
        }
    }

    fun updateWakeWords(map: Map<AgentId, String>, language: VoiceLanguage) {
        wakeWordsMap = map
        preferredLanguage = language
    }

    fun startDirectListening(agentId: AgentId, language: VoiceLanguage = preferredLanguage) {
        mainHandler.post {
            stopSpeaking()
            directTargetAgent = agentId
            preferredLanguage = language
            beginRecognizerSession(isWakeWordMode = false, targetAgent = agentId)
        }
    }

    fun setContinuousWakeWordMode(enabled: Boolean) {
        continuousModeRequested = enabled
        mainHandler.post {
            if (enabled) {
                if (!_status.value.speaking && directTargetAgent == null) {
                    beginRecognizerSession(isWakeWordMode = true, targetAgent = null)
                }
            } else {
                stopListening()
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            directTargetAgent = null
            runCatching { recognizer?.stopListening() }
            runCatching { recognizer?.cancel() }
            _status.value = _status.value.copy(
                listening = false,
                wakeWordStandby = false,
                activeMicAgent = null,
                rmsLevel = 0f
            )
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            runCatching { tts?.stop() }
            _status.value = _status.value.copy(speaking = false, speakingAgent = null)
        }
    }

    fun speak(
        agentId: AgentId,
        text: String,
        pitch: Float = agentId.defaultPitch,
        rate: Float = agentId.defaultRate,
        language: VoiceLanguage = preferredLanguage
    ) {
        val clean = text.replace(Regex("[*_`#]"), "").trim()
        if (clean.isEmpty()) return
        mainHandler.post {
            runCatching { recognizer?.cancel() }
            _status.value = _status.value.copy(
                listening = false,
                activeMicAgent = null,
                speaking = true,
                speakingAgent = agentId,
                rmsLevel = 0f
            )
            if (!ttsReady || tts == null) {
                _status.value = _status.value.copy(speaking = false, speakingAgent = null)
                return@post
            }

            val locale = when {
                containsBanglaScript(clean) || language == VoiceLanguage.BANGLA -> Locale("bn", "BD")
                else -> Locale.US
            }
            val avail = tts?.isLanguageAvailable(locale) ?: TextToSpeech.LANG_NOT_SUPPORTED
            tts?.language = if (avail >= TextToSpeech.LANG_AVAILABLE) locale else Locale.US
            tts?.setPitch(pitch.coerceIn(0.5f, 2.0f))
            tts?.setSpeechRate(rate.coerceIn(0.5f, 2.0f))
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
        }
    }

    private fun beginRecognizerSession(isWakeWordMode: Boolean, targetAgent: AgentId?) {
        if (destroyed) return
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            val msg = "Device speech recognition service is unavailable."
            _status.value = _status.value.copy(listening = false, wakeWordStandby = false, lastError = msg)
            onVoiceError(msg)
            return
        }

        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
        }

        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _status.value = _status.value.copy(
                    listening = true,
                    wakeWordStandby = isWakeWordMode,
                    activeMicAgent = targetAgent,
                    lastError = null
                )
            }

            override fun onBeginningOfSpeech() = Unit

            override fun onRmsChanged(rmsdB: Float) {
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                _status.value = _status.value.copy(rmsLevel = normalized)
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                _status.value = _status.value.copy(listening = false, rmsLevel = 0f)
            }

            override fun onError(error: Int) {
                Log.w(TAG, "SpeechRecognizer error code=$error")
                _status.value = _status.value.copy(
                    listening = false,
                    activeMicAgent = null,
                    rmsLevel = 0f
                )
                if (isWakeWordMode && continuousModeRequested && !destroyed && !_status.value.speaking) {
                    restartStandbySoon(delayMs = if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1200L else 600L)
                } else if (!isWakeWordMode && error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                    val readable = mapRecognizerError(error)
                    _status.value = _status.value.copy(lastError = readable)
                    onVoiceError(readable)
                }
                directTargetAgent = null
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val utterance = matches.firstOrNull().orEmpty().trim()
                val currentDirect = directTargetAgent
                directTargetAgent = null
                _status.value = _status.value.copy(listening = false, activeMicAgent = null, rmsLevel = 0f)

                if (utterance.isNotEmpty()) {
                    if (currentDirect != null) {
                        onDirectCommand(currentDirect, utterance)
                    } else {
                        val matched = detectWakeWord(utterance)
                        if (matched != null) {
                            onWakeWordDetected(matched.first, matched.second)
                        } else if (continuousModeRequested) {
                            restartStandbySoon()
                        }
                    }
                } else if (isWakeWordMode && continuousModeRequested) {
                    restartStandbySoon()
                }
            }

            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, preferredLanguage.bcp47)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        runCatching { recognizer?.startListening(intent) }.onFailure { e ->
            onVoiceError(e.localizedMessage ?: "Failed to start microphone session.")
        }
    }

    private fun detectWakeWord(utterance: String): Pair<AgentId, String>? {
        val lower = utterance.lowercase()
        for ((agentId, wakeWord) in wakeWordsMap) {
            val wakeLower = wakeWord.trim().lowercase()
            val shortTrigger = agentId.shortName.lowercase()
            val idx = lower.indexOf(wakeLower)
            if (idx >= 0) {
                val remainder = utterance.substring(idx + wakeLower.length).trim(' ', ',', '.', ':')
                return agentId to remainder
            }
            if (lower.startsWith("hey $shortTrigger") || lower.startsWith("hi $shortTrigger") || lower.startsWith(shortTrigger)) {
                val remainder = utterance.replaceFirst(Regex("^(hey|hi)?\\s*$shortTrigger[\\s,.:]*", RegexOption.IGNORE_CASE), "").trim()
                return agentId to remainder
            }
        }
        return null
    }

    private fun restartStandbySoon(delayMs: Long = 700L) {
        mainHandler.postDelayed({
            if (continuousModeRequested && !destroyed && !_status.value.speaking && directTargetAgent == null) {
                beginRecognizerSession(isWakeWordMode = true, targetAgent = null)
            }
        }, delayMs)
    }

    private fun containsBanglaScript(text: String): Boolean =
        text.any { it in '\u0980'..'\u09FF' }

    private fun mapRecognizerError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during voice capture."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Voice engine is busy. Try again."
        else -> "Voice input stopped (code $code)."
    }

    fun release() {
        destroyed = true
        continuousModeRequested = false
        mainHandler.post {
            runCatching { recognizer?.destroy() }
            recognizer = null
            runCatching { tts?.stop() }
            runCatching { tts?.shutdown() }
            tts = null
        }
    }
}
