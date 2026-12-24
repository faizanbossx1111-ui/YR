package com.vg.aistudio.service

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

enum class VoiceStatus {
    IDLE,
    LISTENING,
    SPEAKING,
    ERROR
}

enum class VoiceGender(val label: String) {
    MALE("Male"),
    FEMALE("Female"),
    UNSPECIFIED("Unspecified / Other")
}

enum class VoiceLanguageOption(val label: String, val localeTag: String) {
    HINDI("Hindi", "hi-IN"),
    ENGLISH("English", "en-IN"),
    HINGLISH("Hinglish", "en-IN"),
    AUTO("Auto", "")
}

data class InstalledVoiceInfo(
    val name: String,
    val localeTag: String,
    val displayName: String,
    val gender: VoiceGender
)

class VoiceManager(
    private val context: Context
) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var isTtsReady = false

    private val _status = MutableStateFlow(VoiceStatus.IDLE)
    val status: StateFlow<VoiceStatus> = _status.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _recognizedText = MutableStateFlow("")
    val recognizedText: StateFlow<String> = _recognizedText.asStateFlow()

    private val _installedVoices = MutableStateFlow<List<InstalledVoiceInfo>>(emptyList())
    val installedVoices: StateFlow<List<InstalledVoiceInfo>> = _installedVoices.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    var currentPitch: Float = 1.0f
    var currentSpeechRate: Float = 1.0f
    var currentLanguage: VoiceLanguageOption = VoiceLanguageOption.AUTO
    var selectedVoiceName: String? = null

    init {
        tts = TextToSpeech(context.applicationContext, this)
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context.applicationContext).apply {
                setRecognitionListener(createRecognitionListener())
            }
        }
    }

    override fun onInit(initStatus: Int) {
        if (initStatus == TextToSpeech.SUCCESS) {
            isTtsReady = true
            refreshInstalledVoices()
            applyVoiceSettings()
        } else {
            isTtsReady = false
            _lastError.value = "TextToSpeech initialization failed."
        }
    }

    fun refreshInstalledVoices() {
        val rawVoices: Set<Voice> = tts?.voices ?: emptySet()
        val mapped = rawVoices.map { voice ->
            InstalledVoiceInfo(
                name = voice.name,
                localeTag = voice.locale?.toLanguageTag().orEmpty(),
                displayName = "${voice.locale?.displayLanguage ?: "Unknown"} (${voice.name})",
                gender = classifyGenderHeuristic(voice)
            )
        }.sortedBy { it.displayName }
        _installedVoices.value = mapped
    }

    private fun classifyGenderHeuristic(voice: Voice): VoiceGender {
        val token = "${voice.name} ${voice.features?.joinToString(" ").orEmpty()}".lowercase(Locale.ROOT)
        val femaleHints = listOf("female", "-f-", "#female", "woman", "sfg", "tpc", "iad", "heera", "kalpana")
        val maleHints = listOf("male", "-m-", "#male", "man", "rjs", "tpd", "hemant", "ravi")
        return when {
            femaleHints.any { token.contains(it) } -> VoiceGender.FEMALE
            maleHints.any { token.contains(it) } -> VoiceGender.MALE
            else -> VoiceGender.UNSPECIFIED
        }
    }

    fun voicesForGender(gender: VoiceGender): List<InstalledVoiceInfo> =
        _installedVoices.value.filter { it.gender == gender }

    private fun applyVoiceSettings() {
        val engine = tts ?: return
        engine.setPitch(currentPitch.coerceIn(0.5f, 2.0f))
        engine.setSpeechRate(currentSpeechRate.coerceIn(0.5f, 2.0f))

        val targetLocale = when (currentLanguage) {
            VoiceLanguageOption.HINDI -> Locale("hi", "IN")
            VoiceLanguageOption.ENGLISH, VoiceLanguageOption.HINGLISH -> Locale("en", "IN")
            VoiceLanguageOption.AUTO -> Locale.getDefault()
        }
        engine.language = targetLocale

        val desiredName = selectedVoiceName
        if (!desiredName.isNullOrBlank()) {
            engine.voices?.firstOrNull { it.name == desiredName }?.let {
                engine.voice = it
            }
        }
    }

    fun speak(text: String) {
        if (!isTtsReady) {
            _lastError.value = "TTS engine is not ready yet."
            return
        }
        val clean = text.trim()
        if (clean.isEmpty()) {
            stopSpeaking()
            return
        }
        applyVoiceSettings()
        _status.value = VoiceStatus.SPEAKING
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "vg_tts_${System.currentTimeMillis()}")
    }

    fun testVoice(language: VoiceLanguageOption = currentLanguage) {
        val sample = when (language) {
            VoiceLanguageOption.HINDI -> "नमस्ते, मैं VG AI Studio हूँ। आपकी आवाज़ सेटिंग तैयार है।"
            VoiceLanguageOption.HINGLISH -> "Hello bhai, VG AI Studio ki voice bilkul ready hai."
            else -> "Hello, I am VG AI Studio. Your voice settings are ready."
        }
        speak(sample)
    }

    fun stopSpeaking() {
        tts?.stop()
        if (_status.value == VoiceStatus.SPEAKING) _status.value = VoiceStatus.IDLE
    }

    fun startListening(language: VoiceLanguageOption = currentLanguage) {
        val recognizer = speechRecognizer
        if (recognizer == null) {
            _lastError.value = "Speech recognition is not available on this device."
            _status.value = VoiceStatus.ERROR
            return
        }
        stopSpeaking()
        _partialTranscript.value = ""
        _lastError.value = null

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            if (language.localeTag.isNotBlank()) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.localeTag)
            }
        }
        _status.value = VoiceStatus.LISTENING
        recognizer.startListening(intent)
    }

    fun stopListening() {
        speechRecognizer?.stopListening()
        if (_status.value == VoiceStatus.LISTENING) _status.value = VoiceStatus.IDLE
    }

    fun shutdown() {
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
            speechRecognizer = null
        }
        runCatching {
            tts?.stop()
            tts?.shutdown()
            tts = null
            isTtsReady = false
        }
        _status.value = VoiceStatus.IDLE
    }

    private fun createRecognitionListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
            if (_status.value == VoiceStatus.LISTENING) _status.value = VoiceStatus.IDLE
        }
        override fun onError(error: Int) {
            _status.value = VoiceStatus.ERROR
            _lastError.value = "Speech recognition error code: $error"
        }
        override fun onResults(results: Bundle?) {
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            _recognizedText.value = matches?.firstOrNull().orEmpty()
            _partialTranscript.value = ""
            _status.value = VoiceStatus.IDLE
        }
        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            _partialTranscript.value = matches?.firstOrNull().orEmpty()
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
