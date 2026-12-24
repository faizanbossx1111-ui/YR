package com.vg.aistudio.ai

enum class AiProviderType(val displayName: String, val storageKey: String) {
    GEMINI("Gemini AI", "gemini"),
    CLAUDE("Claude AI", "claude"),
    DEEPSEEK("DeepSeek AI", "deepseek");

    companion object {
        fun fromStorage(value: String?): AiProviderType =
            entries.firstOrNull { it.storageKey.equals(value, ignoreCase = true) } ?: GEMINI
    }
}

enum class ThinkingLevel(val label: String, val storageKey: String) {
    LOW("LOW", "low"),
    MEDIUM("MEDIUM", "medium"),
    HIGH("HIGH", "high");

    companion object {
        fun fromStorage(value: String?): ThinkingLevel =
            entries.firstOrNull { it.storageKey.equals(value, ignoreCase = true) } ?: MEDIUM
    }
}

enum class ResponseLanguage(val label: String, val storageKey: String) {
    HINDI("Hindi", "hindi"),
    ENGLISH("English", "english"),
    AUTO("Auto", "auto");

    companion object {
        fun fromStorage(value: String?): ResponseLanguage =
            entries.firstOrNull { it.storageKey.equals(value, ignoreCase = true) } ?: AUTO
    }
}

enum class RequestCapability {
    TEXT,
    CODE,
    IMAGE,
    REASONING
}

enum class ProviderValidationState {
    IDLE,
    CHECKING,
    VALID,
    INVALID,
    MISSING_KEY,
    RATE_LIMITED,
    NETWORK_ERROR
}

data class DiscoveredModel(
    val id: String,
    val displayName: String,
    val provider: AiProviderType,
    val supportsVision: Boolean = false,
    val supportsReasoning: Boolean = false
)

data class ProviderHealthStatus(
    val provider: AiProviderType,
    val hasApiKey: Boolean = false,
    val validationState: ProviderValidationState = ProviderValidationState.IDLE,
    val availableModels: List<DiscoveredModel> = emptyList(),
    val selectedModel: String = "",
    val lastError: String? = null,
    val lastCheckedMillis: Long = 0L
) {
    val isUsable: Boolean
        get() = hasApiKey &&
            validationState == ProviderValidationState.VALID &&
            availableModels.isNotEmpty()
}

data class AiExecutionResult(
    val text: String,
    val usedProvider: AiProviderType,
    val usedModel: String,
    val wasFailover: Boolean = false,
    val attemptedProviders: List<String> = emptyList()
)
