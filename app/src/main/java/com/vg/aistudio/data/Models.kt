package com.vg.aistudio.data

/** Supported AI service providers and their stable preference identifiers. */
enum class AiProvider(val storageValue: String) {
    GEMINI("gemini"),
    CLAUDE("claude"),
    DEEPSEEK("deepseek");

    companion object {
        fun fromStorageValue(value: String): AiProvider =
            entries.firstOrNull { it.storageValue == value } ?: GEMINI
    }
}

/** Reasoning depth requested for an AI response. */
enum class ThinkingLevel(val storageValue: String) {
    LOW("low"),
    MEDIUM("medium"),
    HIGH("high");

    companion object {
        fun fromStorageValue(value: String): ThinkingLevel =
            entries.firstOrNull { it.storageValue == value } ?: MEDIUM
    }
}

/** A single item in a conversation. */
data class ChatMessage(
    val id: String,
    val text: String,
    val isFromUser: Boolean,
    val timestampMillis: Long,
    val attachments: List<AttachmentItem> = emptyList(),
    val isStreaming: Boolean = false
)

/** A user-selected file represented by its content URI and display metadata. */
data class AttachmentItem(
    val uri: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long? = null
)

/** One visible entry from an integrated terminal session. */
data class TerminalEntry(
    val id: String,
    val command: String,
    val output: String,
    val timestampMillis: Long,
    val isError: Boolean = false
)

/** Current connection state for a provider or remote service. */
data class ConnectionStatus(
    val isConnected: Boolean,
    val message: String,
    val checkedAtMillis: Long? = null
)
