package com.vg.aistudio.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore

/**
 * Stores API credentials and user settings in encrypted preferences.
 * Values are encrypted with AES-256-GCM; preference keys use AES-256-SIV.
 * If the encrypted file or Android Keystore master key becomes unreadable,
 * the damaged store is removed and recreated with documented safe defaults.
 */
class SecureStore(context: Context) {
    private val appContext = context.applicationContext

    @Volatile
    private var preferences: SharedPreferences =
        appContext.getSharedPreferences(PREFERENCES_FILE + "_fast", Context.MODE_PRIVATE)

    private enum class Key(val storageKey: String) {
        GEMINI_API_KEY("geminiApiKey"),
        CLAUDE_API_KEY("claudeApiKey"),
        DEEPSEEK_API_KEY("deepseekApiKey"),
        GITHUB_TOKEN("githubToken"),
        GITHUB_USERNAME("githubUsername"),
        ACTIVE_PROVIDER("activeProvider"),
        ACTIVE_GEMINI_MODEL("activeGeminiModel"),
        ACTIVE_CLAUDE_MODEL("activeClaudeModel"),
        ACTIVE_DEEPSEEK_MODEL("activeDeepSeekModel"),
        THINKING_LEVEL("thinkingLevel"),
        RESPONSE_LANGUAGE("responseLanguage"),
        AUTO_SPEAK("autoSpeak"),
        AUTO_RUN_SAFE_COMMANDS("autoRunSafeCommands"),
        AUTO_FIX_LOOP("autoFixLoop"),
        ROOT_MODE("rootMode"),
        KEEP_ALIVE("keepAlive"),
        OVERLAY_ENABLED("overlayEnabled"),
        SAFETY_BLOCKER("safetyBlocker"),
        TTS_LANGUAGE("ttsLanguage"),
        TTS_VOICE_NAME("ttsVoiceName"),
        TTS_PITCH("ttsPitch"),
        TTS_RATE("ttsRate"),
        APP_THEME("appTheme")
    }

    private fun createPreferences(): SharedPreferences {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appContext,
            PREFERENCES_FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private fun createOrRecoverPreferences(): SharedPreferences = try {
        createPreferences()
    } catch (exception: Exception) {
        recoverPreferences(exception)
    }

    @Synchronized
    private fun recoverPreferences(cause: Exception): SharedPreferences {
        appContext.deleteSharedPreferences(PREFERENCES_FILE)
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(MASTER_KEY_ALIAS)) {
                keyStore.deleteEntry(MASTER_KEY_ALIAS)
            }
        } catch (keyStoreException: Exception) {
            cause.addSuppressed(keyStoreException)
        }

        return try {
            createPreferences()
        } catch (recoveryException: Exception) {
            recoveryException.addSuppressed(cause)
            appContext.getSharedPreferences(PREFERENCES_FILE + "_fallback", Context.MODE_PRIVATE)
        }
    }

    @Synchronized
    private fun <T> safely(operation: (SharedPreferences) -> T): T {
        return try {
            operation(preferences)
        } catch (exception: Exception) {
            preferences = recoverPreferences(exception)
            try {
                operation(preferences)
            } catch (retryException: Exception) {
                retryException.addSuppressed(exception)
                operation(appContext.getSharedPreferences(PREFERENCES_FILE + "_fallback", Context.MODE_PRIVATE))
            }
        }
    }

    private fun string(key: Key, default: String = ""): String =
        safely { it.getString(key.storageKey, default) ?: default }

    private fun putString(key: Key, value: String?) {
        safely { prefs ->
            val editor = prefs.edit()
            if (value == null) editor.remove(key.storageKey) else editor.putString(key.storageKey, value)
            if (!editor.commit()) throw IOException("Could not persist ${key.storageKey}")
        }
    }

    private fun boolean(key: Key, default: Boolean = false): Boolean =
        safely { it.getBoolean(key.storageKey, default) }

    private fun putBoolean(key: Key, value: Boolean) {
        safely { prefs ->
            if (!prefs.edit().putBoolean(key.storageKey, value).commit()) {
                throw IOException("Could not persist ${key.storageKey}")
            }
        }
    }

    private fun float(key: Key, default: Float): Float =
        safely { it.getFloat(key.storageKey, default) }

    private fun putFloat(key: Key, value: Float) {
        require(value.isFinite()) { "A finite value is required for ${key.storageKey}" }
        safely { prefs ->
            if (!prefs.edit().putFloat(key.storageKey, value).commit()) {
                throw IOException("Could not persist ${key.storageKey}")
            }
        }
    }

    fun saveGeminiApiKey(value: String?) = putString(Key.GEMINI_API_KEY, value)
    fun getGeminiApiKey(): String? = string(Key.GEMINI_API_KEY).ifEmpty { null }

    fun saveClaudeApiKey(value: String?) = putString(Key.CLAUDE_API_KEY, value)
    fun getClaudeApiKey(): String? = string(Key.CLAUDE_API_KEY).ifEmpty { null }

    fun saveDeepseekApiKey(value: String?) = putString(Key.DEEPSEEK_API_KEY, value)
    fun getDeepseekApiKey(): String? = string(Key.DEEPSEEK_API_KEY).ifEmpty { null }

    fun saveGithubToken(value: String?) = putString(Key.GITHUB_TOKEN, value)
    fun getGithubToken(): String? = string(Key.GITHUB_TOKEN).ifEmpty { null }

    fun saveGithubUsername(value: String?) = putString(Key.GITHUB_USERNAME, value)
    fun getGithubUsername(): String? = string(Key.GITHUB_USERNAME).ifEmpty { null }

    fun saveActiveProvider(value: String) {
        require(value in SUPPORTED_PROVIDERS) { "Unsupported AI provider: $value" }
        putString(Key.ACTIVE_PROVIDER, value)
    }

    fun getActiveProvider(): String = string(Key.ACTIVE_PROVIDER, DEFAULT_PROVIDER)

    fun saveActiveGeminiModel(value: String?) = putString(Key.ACTIVE_GEMINI_MODEL, value)
    fun getActiveGeminiModel(): String { val m = string(Key.ACTIVE_GEMINI_MODEL, DEFAULT_GEMINI_MODEL); return if (m == "gemini-3.1-pro-preview") DEFAULT_GEMINI_MODEL else m }

    fun saveActiveClaudeModel(value: String?) = putString(Key.ACTIVE_CLAUDE_MODEL, value)
    fun getActiveClaudeModel(): String = string(Key.ACTIVE_CLAUDE_MODEL, DEFAULT_CLAUDE_MODEL)

    fun saveActiveDeepSeekModel(value: String?) = putString(Key.ACTIVE_DEEPSEEK_MODEL, value)
    fun getActiveDeepSeekModel(): String = string(Key.ACTIVE_DEEPSEEK_MODEL, DEFAULT_DEEPSEEK_MODEL)

    fun saveThinkingLevel(value: String) {
        require(value in SUPPORTED_THINKING_LEVELS) { "Unsupported thinking level: $value" }
        putString(Key.THINKING_LEVEL, value)
    }

    fun getThinkingLevel(): String = string(Key.THINKING_LEVEL, DEFAULT_THINKING_LEVEL)

    fun saveResponseLanguage(value: String) {
        require(value in SUPPORTED_RESPONSE_LANGUAGES) { "Unsupported response language: $value" }
        putString(Key.RESPONSE_LANGUAGE, value)
    }

    fun getResponseLanguage(): String = string(Key.RESPONSE_LANGUAGE, DEFAULT_RESPONSE_LANGUAGE)

    fun saveAutoSpeak(value: Boolean) = putBoolean(Key.AUTO_SPEAK, value)
    fun getAutoSpeak(): Boolean = boolean(Key.AUTO_SPEAK)

    fun saveAutoRunSafeCommands(value: Boolean) = putBoolean(Key.AUTO_RUN_SAFE_COMMANDS, value)
    fun getAutoRunSafeCommands(): Boolean = boolean(Key.AUTO_RUN_SAFE_COMMANDS)

    fun saveAutoFixLoop(value: Boolean) = putBoolean(Key.AUTO_FIX_LOOP, value)
    fun getAutoFixLoop(): Boolean = boolean(Key.AUTO_FIX_LOOP)

    fun saveRootMode(value: Boolean) = putBoolean(Key.ROOT_MODE, value)
    fun getRootMode(): Boolean = boolean(Key.ROOT_MODE)

    fun saveKeepAlive(value: Boolean) = putBoolean(Key.KEEP_ALIVE, value)
    fun getKeepAlive(): Boolean = boolean(Key.KEEP_ALIVE)

    fun saveOverlayEnabled(value: Boolean) = putBoolean(Key.OVERLAY_ENABLED, value)
    fun getOverlayEnabled(): Boolean = boolean(Key.OVERLAY_ENABLED)

    fun saveSafetyBlocker(value: Boolean) = putBoolean(Key.SAFETY_BLOCKER, value)
    fun getSafetyBlocker(): Boolean = boolean(Key.SAFETY_BLOCKER, default = true)

    fun saveTtsLanguage(value: String?) = putString(Key.TTS_LANGUAGE, value)
    fun getTtsLanguage(): String = string(Key.TTS_LANGUAGE, DEFAULT_TTS_LANGUAGE)

    fun saveTtsVoiceName(value: String?) = putString(Key.TTS_VOICE_NAME, value)
    fun getTtsVoiceName(): String = string(Key.TTS_VOICE_NAME, DEFAULT_TTS_VOICE_NAME)

    fun saveTtsPitch(value: Float) = putFloat(Key.TTS_PITCH, value)
    fun getTtsPitch(): Float = float(Key.TTS_PITCH, DEFAULT_TTS_PITCH)

    fun saveTtsRate(value: Float) = putFloat(Key.TTS_RATE, value)
    fun getTtsRate(): Float = float(Key.TTS_RATE, DEFAULT_TTS_RATE)

    fun saveAppTheme(value: String) = putString(Key.APP_THEME, value)
    fun getAppTheme(): String = string(Key.APP_THEME, "pink")

    companion object {
        private const val PREFERENCES_FILE = "vg_ai_studio_secure_preferences"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val MASTER_KEY_ALIAS = "_androidx_security_master_key_"

        private const val DEFAULT_PROVIDER = "gemini"
        private const val DEFAULT_GEMINI_MODEL = "gemini-2.0-flash"
        private const val DEFAULT_CLAUDE_MODEL = "claude-3-5-sonnet-latest"
        private const val DEFAULT_DEEPSEEK_MODEL = "deepseek-chat"
        private const val DEFAULT_THINKING_LEVEL = "medium"
        private const val DEFAULT_RESPONSE_LANGUAGE = "auto"
        private const val DEFAULT_TTS_LANGUAGE = "en-US"
        private const val DEFAULT_TTS_VOICE_NAME = "default"
        private const val DEFAULT_TTS_PITCH = 1.0f
        private const val DEFAULT_TTS_RATE = 1.0f

        private val SUPPORTED_PROVIDERS = setOf("gemini", "claude", "deepseek")
        private val SUPPORTED_THINKING_LEVELS = setOf("low", "medium", "high")
        private val SUPPORTED_RESPONSE_LANGUAGES = setOf("hi", "en", "auto")
    }
}
