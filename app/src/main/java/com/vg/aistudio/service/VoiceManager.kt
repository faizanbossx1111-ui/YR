package com.vg.aistudio.service

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.vg.aistudio.data.SecureStore
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The current lifecycle and user-facing status of voice interaction. */
enum class VoiceStatusCode {
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING,
    ERROR,
    SHUTDOWN
}

data class VoiceStatus(
    val isListening: Boolean = false,
    val status: VoiceStatusCode = VoiceStatusCode.IDLE,
    val message: String = "Ready",
    val languageTag: String? = null
)

/** Android does not standardize voice gender; these labels are heuristic only. */
enum class InstalledVoiceLabel(val displayLabel: String) {
    FEMALE_SOFT("Female / Soft (heuristic)"),
    MALE("Male (heuristic)"),
    UNSPECIFIED("Unspecified")
}

data class InstalledVoiceOption(
    val name: String,
    val languageTag: String,
    val displayName: String,
    val quality: Int,
    val latency: Int,
    val requiresNetwork: Boolean,
    val label: InstalledVoiceLabel
)

/** Coordinates Android speech recognition and speech synthesis on the main thread. */
class VoiceManager(
    context: Context,
    private val secureStore: SecureStore = SecureStore(context)
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val mutableState = MutableStateFlow(VoiceStatus())
    val state: StateFlow<VoiceStatus> = mutableState.asStateFlow()

    private val mutablePartialTranscripts = MutableSharedFlow<String>(
        replay = 0,
        extraBufferCapacity = EVENT_BUFFER_SIZE,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
    )
    val partialTranscripts: SharedFlow<String> = mutablePartialTranscripts.asSharedFlow()

    private val mutableRecognizedText = MutableSharedFlow<String>(
        replay = 0,
        extraBufferCapacity = EVENT_BUFFER_SIZE,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
    )
    val recognizedText: SharedFlow<String> = mutableRecognizedText.asSharedFlow()

    private val mutableErrors = MutableSharedFlow<String>(
        replay = 0,
        extraBufferCapacity = EVENT_BUFFER_SIZE,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
    )
    val errors: SharedFlow<String> = mutableErrors.asSharedFlow()

    private val mutableInstalledVoices = MutableStateFlow<List<InstalledVoiceOption>>(emptyList())
    val installedVoices: StateFlow<List<InstalledVoiceOption>> = mutableInstalledVoices.asStateFlow()

    // The following engine fields are accessed only from the main looper.
    private var speechRecognizer: SpeechRecognizer? = null
    private var textToSpeech: TextToSpeech? = null
    private var ttsReady = false
    private var isShutdown = false
    private var activeRecognitionLanguage: String? = null
    private var ttsLanguageTag = DEFAULT_TTS_LANGUAGE
    private var selectedVoiceName = DEFAULT_VOICE_NAME
    private var pitch = 1.0f
    private var speechRate = 1.0f

    init {
        scope.launch {
            val settings = runCatching {
                VoiceSettings(
                    language = secureStore.getTtsLanguage(),
                    voiceName = secureStore.getTtsVoiceName(),
                    pitch = secureStore.getTtsPitch(),
                    rate = secureStore.getTtsRate()
                )
            }.getOrElse {
                VoiceSettings()
            }
            withContext(Dispatchers.Main.immediate) {
                if (!isShutdown) {
                    ttsLanguageTag = normalizeLanguage(settings.language, allowAuto = true)
                        ?: DEFAULT_TTS_LANGUAGE
                    selectedVoiceName = settings.voiceName.ifBlank { DEFAULT_VOICE_NAME }
                    pitch = settings.pitch.safeClamped()
                    speechRate = settings.rate.safeClamped()
                    initializeTextToSpeech()
                }
            }
        }
    }

    /** Starts listening after checking both runtime permission and device recognizer availability. */
    fun startListening(language: String? = null) {
        mainHandler.post {
            if (isShutdown) return@post
            if (!hasRecordAudioPermission()) {
                reportError("Microphone permission is not granted.")
                return@post
            }
            if (!runCatching { SpeechRecognizer.isRecognitionAvailable(appContext) }.getOrDefault(false)) {
                reportError("Speech recognition is not available on this device.")
                return@post
            }
            val tag = resolveRecognitionLanguage(language)
            if (tag == null) {
                reportError("Unsupported speech language. Use hi-IN, en-IN, en-US, Hinglish, or auto.")
                return@post
            }
            try {
                releaseSpeechRecognizer()
                val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
                speechRecognizer = recognizer
                recognizer.setRecognitionListener(recognitionListener)
                activeRecognitionLanguage = tag
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                    putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
                }
                recognizer.startListening(intent)
                mutableState.value = VoiceStatus(
                    isListening = true,
                    status = VoiceStatusCode.LISTENING,
                    message = "Listening",
                    languageTag = tag
                )
            } catch (exception: Exception) {
                releaseSpeechRecognizer()
                reportError(exception.message ?: "Unable to start speech recognition.")
            }
        }
    }

    /** Stops an active recognition session without destroying the reusable recognizer. */
    fun stopListening() {
        mainHandler.post {
            if (isShutdown) return@post
            val recognizer = speechRecognizer
            if (recognizer == null) {
                if (mutableState.value.status == VoiceStatusCode.LISTENING) {
                    mutableState.value = mutableState.value.copy(
                        isListening = false,
                        status = VoiceStatusCode.IDLE,
                        message = "Ready"
                    )
                }
                return@post
            }
            try {
                recognizer.stopListening()
                mutableState.value = mutableState.value.copy(
                    isListening = false,
                    status = VoiceStatusCode.PROCESSING,
                    message = "Processing speech"
                )
            } catch (exception: Exception) {
                releaseSpeechRecognizer()
                reportError(exception.message ?: "Unable to stop speech recognition.")
            }
        }
    }

    /** Speaks non-empty text with the current persisted voice settings. */
    fun speak(text: String) {
        mainHandler.post {
            if (isShutdown) return@post
            val utterance = text.trim()
            if (utterance.isEmpty()) {
                reportError("There is no text to speak.")
                return@post
            }
            val engine = textToSpeech
            if (!ttsReady || engine == null) {
                reportError("Text-to-speech is not ready.")
                return@post
            }
            try {
                engine.speak(utterance, TextToSpeech.QUEUE_FLUSH, Bundle(), UUID.randomUUID().toString())
            } catch (exception: Exception) {
                reportError(exception.message ?: "Unable to speak text.")
            }
        }
    }

    /** Speaks a short sample in the active language and voice. */
    fun testVoice() {
        mainHandler.post {
            if (isShutdown) return@post
            val language = resolveTtsLocale(ttsLanguageTag)
            val sample = when (language.language) {
                "hi" -> "नमस्ते। यह आवाज़ का परीक्षण है।"
                else -> "Hello. This is a voice test."
            }
            speak(sample)
        }
    }

    /** Sets the synthesis language to hi-IN, en-IN, en-US, Hinglish (en-IN), or device locale (auto). */
    fun setTtsLanguage(language: String) {
        mainHandler.post {
            if (isShutdown) return@post
            val normalized = normalizeLanguage(language, allowAuto = true)
            if (normalized == null) {
                reportError("Unsupported TTS language. Use hi-IN, en-IN, en-US, Hinglish, or auto.")
                return@post
            }
            ttsLanguageTag = normalized
            persist { secureStore.saveTtsLanguage(normalized) }
            if (ttsReady) applyTtsLanguage()
        }
    }

    /** Selects an installed engine voice by its Android Voice.name, or "default". */
    fun setVoice(name: String) {
        mainHandler.post {
            if (isShutdown) return@post
            val requested = name.trim()
            if (requested.isEmpty()) {
                reportError("Voice name must not be empty.")
                return@post
            }
            selectedVoiceName = requested
            persist { secureStore.saveTtsVoiceName(requested) }
            if (ttsReady) applySelectedVoice()
        }
    }

    /** Sets and persists pitch, clamped to the supported range 0.5–2.0. */
    fun setPitch(value: Float) {
        mainHandler.post {
            if (isShutdown) return@post
            if (!value.isFinite()) {
                reportError("Pitch must be a finite number.")
                return@post
            }
            pitch = value.coerceIn(MIN_SETTING, MAX_SETTING)
            persist { secureStore.saveTtsPitch(pitch) }
            runCatching { textToSpeech?.setPitch(pitch) }
                .onFailure { reportError(it.message ?: "Unable to set speech pitch.") }
        }
    }

    /** Sets and persists rate, clamped to the supported range 0.5–2.0. */
    fun setSpeechRate(value: Float) {
        mainHandler.post {
            if (isShutdown) return@post
            if (!value.isFinite()) {
                reportError("Speech rate must be a finite number.")
                return@post
            }
            speechRate = value.coerceIn(MIN_SETTING, MAX_SETTING)
            persist { secureStore.saveTtsRate(speechRate) }
            runCatching { textToSpeech?.setSpeechRate(speechRate) }
                .onFailure { reportError(it.message ?: "Unable to set speech rate.") }
        }
    }

    /** Releases both platform engines. Calls made after shutdown are ignored. */
    fun shutdown() {
        mainHandler.post {
            if (isShutdown) return@post
            isShutdown = true
            releaseSpeechRecognizer()
            val engine = textToSpeech
            textToSpeech = null
            ttsReady = false
            if (engine != null) {
                runCatching { engine.stop() }
                runCatching { engine.shutdown() }
            }
            mutableInstalledVoices.value = emptyList()
            mutableState.value = VoiceStatus(
                isListening = false,
                status = VoiceStatusCode.SHUTDOWN,
                message = "Voice manager shut down"
            )
            scope.cancel()
        }
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = onMain {
            if (!isShutdown) mutableState.value = VoiceStatus(
                isListening = true,
                status = VoiceStatusCode.LISTENING,
                message = "Listening",
                languageTag = activeRecognitionLanguage
            )
        }

        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() = onMain {
            if (!isShutdown) mutableState.value = mutableState.value.copy(
                isListening = false,
                status = VoiceStatusCode.PROCESSING,
                message = "Processing speech"
            )
        }

        override fun onError(error: Int) = onMain {
            if (isShutdown) return@onMain
            val recognitionLanguage = activeRecognitionLanguage
            releaseSpeechRecognizer()
            mutableErrors.tryEmit(recognitionErrorMessage(error))
            mutableState.value = VoiceStatus(
                status = VoiceStatusCode.ERROR,
                message = recognitionErrorMessage(error),
                languageTag = recognitionLanguage
            )
        }

        override fun onResults(results: Bundle?) = onMain {
            if (isShutdown) return@onMain
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.trim().orEmpty()
            val recognitionLanguage = activeRecognitionLanguage
            if (text.isNotEmpty()) mutableRecognizedText.tryEmit(text)
            releaseSpeechRecognizer()
            mutableState.value = VoiceStatus(
                status = VoiceStatusCode.IDLE,
                message = if (text.isEmpty()) "No speech was recognized" else "Speech recognized",
                languageTag = recognitionLanguage
            )
        }

        override fun onPartialResults(partialResults: Bundle?) = onMain {
            if (isShutdown) return@onMain
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.trim().orEmpty()
            if (text.isNotEmpty()) mutablePartialTranscripts.tryEmit(text)
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun initializeTextToSpeech() {
        if (isShutdown || textToSpeech != null) return
        try {
            textToSpeech = TextToSpeech(appContext) { result ->
                onMain {
                    if (isShutdown) return@onMain
                    val engine = textToSpeech ?: return@onMain
                    if (result != TextToSpeech.SUCCESS) {
                        ttsReady = false
                        reportError("Text-to-speech engine initialization failed.")
                        return@onMain
                    }
                    ttsReady = true
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = onMain {
                            if (!isShutdown) mutableState.value = mutableState.value.copy(
                                status = VoiceStatusCode.SPEAKING,
                                message = "Speaking"
                            )
                        }

                        override fun onDone(utteranceId: String?) = onMain {
                            if (!isShutdown && mutableState.value.status == VoiceStatusCode.SPEAKING) {
                                mutableState.value = mutableState.value.copy(
                                    status = VoiceStatusCode.IDLE,
                                    message = "Ready"
                                )
                            }
                        }

                        @Deprecated("Deprecated by Android; retained for engines using the legacy callback")
                        override fun onError(utteranceId: String?) = onMain {
                            if (!isShutdown) reportError("Text-to-speech playback failed.")
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) = onMain {
                            if (!isShutdown) reportError("Text-to-speech playback failed (code $errorCode).")
                        }
                    })
                    applyTtsLanguage()
                    applySelectedVoice()
                    runCatching { engine.setPitch(pitch) }
                    runCatching { engine.setSpeechRate(speechRate) }
                    updateInstalledVoices(engine)
                }
            }
        } catch (exception: Exception) {
            textToSpeech = null
            ttsReady = false
            reportError(exception.message ?: "Unable to create text-to-speech engine.")
        }
    }

    private fun applyTtsLanguage() {
        val engine = textToSpeech ?: return
        val locale = resolveTtsLocale(ttsLanguageTag)
        val result = runCatching { engine.setLanguage(locale) }.getOrElse {
            reportError(it.message ?: "Unable to set the TTS language.")
            return
        }
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            reportError("TTS language ${locale.toLanguageTag()} is not available on this device.")
        } else {
            updateInstalledVoices(engine)
        }
    }

    private fun applySelectedVoice() {
        val engine = textToSpeech ?: return
        if (selectedVoiceName == DEFAULT_VOICE_NAME) return
        val voice = runCatching { engine.voices?.firstOrNull { it.name == selectedVoiceName } }.getOrNull()
        if (voice == null) {
            reportError("The selected TTS voice is not installed: $selectedVoiceName")
            return
        }
        val result = runCatching { engine.voice = voice }.exceptionOrNull()
        if (result != null) reportError(result.message ?: "Unable to select TTS voice.")
    }

    private fun updateInstalledVoices(engine: TextToSpeech) {
        val voices = runCatching { engine.voices.orEmpty() }.getOrElse {
            reportError(it.message ?: "Unable to list installed TTS voices.")
            emptySet()
        }
        mutableInstalledVoices.value = voices
            .map { it.toOption() }
            .sortedWith(compareBy<InstalledVoiceOption> { it.languageTag }.thenBy { it.name })
    }

    private fun Voice.toOption(): InstalledVoiceOption {
        val localeTag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            locale.toLanguageTag()
        } else {
            locale.toString()
        }
        return InstalledVoiceOption(
            name = name,
            languageTag = localeTag,
            displayName = name.replace('_', ' ').replace('-', ' '),
            quality = quality,
            latency = latency,
            requiresNetwork = isNetworkConnectionRequired,
            label = classifyVoice(name, features)
        )
    }

    /** Name/features heuristic only; the Android Voice API has no standardized gender field. */
    private fun classifyVoice(name: String, features: Set<String>): InstalledVoiceLabel {
        val tokens = (name + " " + features.joinToString(" "))
            .lowercase(Locale.ROOT)
            .split(Regex("[^a-z]+"))
            .filter(String::isNotEmpty)
            .toSet()
        val femaleTerms = setOf("female", "woman", "women", "girl", "soft", "feminine")
        val maleTerms = setOf("male", "man", "men", "boy", "masculine")
        val female = tokens.any(femaleTerms::contains)
        val male = tokens.any(maleTerms::contains)
        return when {
            female && !male -> InstalledVoiceLabel.FEMALE_SOFT
            male && !female -> InstalledVoiceLabel.MALE
            else -> InstalledVoiceLabel.UNSPECIFIED
        }
    }

    private fun releaseSpeechRecognizer() {
        val recognizer = speechRecognizer
        speechRecognizer = null
        activeRecognitionLanguage = null
        if (recognizer != null) {
            runCatching { recognizer.cancel() }
            runCatching { recognizer.destroy() }
        }
    }

    private fun resolveRecognitionLanguage(requested: String?): String? {
        val normalized = normalizeLanguage(requested ?: AUTO_LANGUAGE, allowAuto = true) ?: return null
        return if (normalized == AUTO_LANGUAGE) deviceLocaleTag() else normalized
    }

    private fun normalizeLanguage(value: String, allowAuto: Boolean): String? {
        val candidate = value.trim().replace('_', '-')
        if (allowAuto && candidate.equals(AUTO_LANGUAGE, ignoreCase = true)) return AUTO_LANGUAGE
        if (candidate.equals(HINGLISH_LANGUAGE, ignoreCase = true)) return "en-IN"
        return SUPPORTED_LANGUAGES.firstOrNull { it.equals(candidate, ignoreCase = true) }
    }

    private fun resolveTtsLocale(tag: String): Locale =
        if (tag == AUTO_LANGUAGE) Locale.getDefault() else Locale.forLanguageTag(tag)

    private fun deviceLocaleTag(): String {
        val locale = Locale.getDefault()
        val tag = locale.toLanguageTag()
        return when {
            tag.startsWith("hi", ignoreCase = true) -> "hi-IN"
            tag.startsWith("en-IN", ignoreCase = true) -> "en-IN"
            tag.startsWith("en", ignoreCase = true) -> "en-US"
            else -> tag.takeIf { it.isNotBlank() && it != "und" } ?: DEFAULT_TTS_LANGUAGE
        }
    }

    private fun hasRecordAudioPermission(): Boolean =
        appContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun reportError(message: String) {
        val safeMessage = message.ifBlank { "Voice operation failed." }
        mutableErrors.tryEmit(safeMessage)
        mutableState.value = VoiceStatus(
            isListening = false,
            status = VoiceStatusCode.ERROR,
            message = safeMessage,
            languageTag = activeRecognitionLanguage
        )
    }

    private fun recognitionErrorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording failed."
        SpeechRecognizer.ERROR_CLIENT -> "Speech recognition was interrupted."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is not granted."
        SpeechRecognizer.ERROR_NETWORK -> "Network error during speech recognition."
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition network timed out."
        SpeechRecognizer.ERROR_NO_MATCH -> "No speech was recognized."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy."
        SpeechRecognizer.ERROR_SERVER -> "Speech recognition service failed."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech was heard."
        else -> "Speech recognition failed (code $error)."
    }

    private fun persist(operation: () -> Unit) {
        scope.launch {
            runCatching(operation).onFailure { exception ->
                onMain {
                    if (!isShutdown) {
                        mutableErrors.tryEmit(exception.message ?: "Could not save voice settings.")
                    }
                }
            }
        }
    }

    private fun onMain(operation: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) operation() else mainHandler.post(operation)
    }

    private data class VoiceSettings(
        val language: String = DEFAULT_TTS_LANGUAGE,
        val voiceName: String = DEFAULT_VOICE_NAME,
        val pitch: Float = 1.0f,
        val rate: Float = 1.0f
    )

    private fun Float.safeClamped(): Float =
        if (isFinite()) coerceIn(MIN_SETTING, MAX_SETTING) else 1.0f

    private companion object {
        const val EVENT_BUFFER_SIZE = 64
        const val MIN_SETTING = 0.5f
        const val MAX_SETTING = 2.0f
        const val AUTO_LANGUAGE = "auto"
        const val HINGLISH_LANGUAGE = "hinglish"
        const val DEFAULT_TTS_LANGUAGE = "en-US"
        const val DEFAULT_VOICE_NAME = "default"
        val SUPPORTED_LANGUAGES = listOf("hi-IN", "en-IN", "en-US")
    }
}
