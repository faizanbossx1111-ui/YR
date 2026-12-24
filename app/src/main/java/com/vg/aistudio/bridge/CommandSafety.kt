package com.vg.aistudio.bridge

import com.vg.aistudio.data.SecureStore
import java.util.Locale

/** Result returned by [CommandSafety.inspect] before a shell command is dispatched. */
data class CommandSafetyDecision(
    val allowed: Boolean,
    val reason: String? = null
)

/**
 * Pattern-based guard for obviously destructive shell commands.
 * This is a safety layer, not a shell sandbox: callers must still require consent
 * for commands that can modify data or access privileged resources.
 */
class CommandSafety(private val secureStore: SecureStore) {

    /** Inspects a command, denying known destructive patterns when safetyBlocker is enabled. */
    fun inspect(command: String): CommandSafetyDecision {
        if (command.isBlank()) {
            return CommandSafetyDecision(allowed = false, reason = "The command is empty.")
        }

        val blockerEnabled = try {
            secureStore.getSafetyBlocker()
        } catch (_: Exception) {
            return CommandSafetyDecision(
                allowed = false,
                reason = "Safety settings could not be read, so command execution was blocked."
            )
        }
        if (!blockerEnabled) return CommandSafetyDecision(allowed = true)

        val normalized = command
            .replace('\u0000', ' ')
            .lowercase(Locale.ROOT)
            .replace(UNICODE_WHITESPACE, " ")

        val matchedRule = BLOCKED_PATTERNS.firstOrNull { it.pattern.containsMatchIn(normalized) }
        return if (matchedRule == null) {
            CommandSafetyDecision(allowed = true)
        } else {
            CommandSafetyDecision(allowed = false, reason = matchedRule.reason)
        }
    }

    private data class BlockedPattern(val pattern: Regex, val reason: String)

    companion object {
        private val UNICODE_WHITESPACE = Regex("[\\t\\n\\r\\u000B\\u000C\\u0085\\u00A0]+")

        private val BLOCKED_PATTERNS = listOf(
            BlockedPattern(
                Regex("(?<![\\w.-])(?:(?:sudo|doas)\\s+|su\\s+-c\\s+)*(?:\\S*/)?rm\\s+(?:-[a-z]*[rf][a-z]*\\s+|--(?:recursive|force|no-preserve-root)\\s+)*(?:--no-preserve-root\\s+)?(?:/|/\\*|/boot(?:/\\S*)?|/system(?:/\\S*)?|/vendor(?:/\\S*)?|/product(?:/\\S*)?|/data(?:/\\S*)?|/dev/block(?:/\\S*)?|/sdcard(?:/\\S*)?|/storage(?:/\\S*)?)(?=\\s|$|[;&|])"),
                "Blocked: recursive deletion targets the device root or a protected system/storage path."
            ),
            BlockedPattern(
                Regex("(?<![\\w.-])mkfs(?:\\.[a-z0-9_-]+)?\\b"),
                "Blocked: filesystem-formatting commands can erase an entire partition."
            ),
            BlockedPattern(
                Regex("(?<![\\w.-])dd\\s+[^;&|\\n]*(?:\\bif\\s*=|\\bof\\s*=\\s*/dev/block)"),
                "Blocked: raw disk-copy commands can overwrite storage or system partitions."
            ),
            BlockedPattern(
                Regex("(?<![\\w.-])fastboot\\s+(?:erase|format|flash)\\s+(?:--?[\\w-]+\\s+)*(?:boot(?:_?[ab])?|system(?:_?[ab])?|vendor(?:_?[ab])?|product(?:_?[ab])?|recovery|userdata|super)\\b"),
                "Blocked: fastboot can erase or replace a system, boot, recovery, or user-data partition."
            ),
            BlockedPattern(
                Regex("(?<![\\w.-])(?:wipefs|blkdiscard)\\b"),
                "Blocked: this command can remove filesystem signatures or discard a storage device."
            ),
            BlockedPattern(
                Regex("(?<![\\w.-])(?:parted|sfdisk|fdisk)\\b[^;&|\\n]*(?:\\b(?:mklabel|mkpart|--wipe|--delete|delete)\\b)"),
                "Blocked: partition-table modification can make device data inaccessible."
            ),
            BlockedPattern(
                Regex(":\\s*\\(\\s*\\)\\s*\\{\\s*:\\s*\\|\\s*:\\s*&\\s*\\}\\s*;?\\s*:") ,
                "Blocked: this is a shell fork bomb that can make the device unusable."
            ),
            BlockedPattern(
                Regex("(?<![\\w.-])find\\s+/(?:\\s+[^;&|\\n]*)?\\s+-delete\\b"),
                "Blocked: deleting files recursively from the device root is not allowed."
            )
        )
    }
}
