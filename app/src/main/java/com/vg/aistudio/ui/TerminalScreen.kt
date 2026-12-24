package com.vg.aistudio.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class TerminalLogItem(
    val id: String,
    val command: String,
    val output: String,
    val isError: Boolean = false,
    val exitCode: Int? = null,
    val status: String = "DONE",
    val timestampMillis: Long = System.currentTimeMillis()
)

enum class SafetyCheckResult {
    SAFE,
    NEEDS_CONFIRMATION,
    BLOCKED
}

object TerminalSafetyGuard {
    private val blockedPatterns = listOf(
        "rm -rf /",
        "rm -rf /*",
        "mkfs",
        "dd if=",
        ":(){:|:&};:",
        "format "
    )
    private val confirmPatterns = listOf(
        "rm -rf",
        "rm -r",
        "su ",
        "sudo ",
        "chmod 777",
        "chown ",
        "reboot",
        "pkg uninstall",
        "apt remove"
    )

    fun evaluate(command: String): SafetyCheckResult {
        val c = command.trim().lowercase(Locale.ROOT)
        if (blockedPatterns.any { c.contains(it) }) return SafetyCheckResult.BLOCKED
        if (confirmPatterns.any { c.contains(it) }) return SafetyCheckResult.NEEDS_CONFIRMATION
        return SafetyCheckResult.SAFE
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AdvancedTerminalScreen(
    termuxConnected: Boolean,
    isRooted: Boolean,
    aiConnected: Boolean,
    logs: List<TerminalLogItem>,
    onAutoSetupTermux: () -> Unit,
    onCheckStatus: () -> Unit,
    onClearLogs: () -> Unit,
    onExecuteCommand: (String) -> Unit,
    onSendOutputToAi: (TerminalLogItem) -> Unit
) {
    val palette = LocalLiquidGlass.current
    var commandInput by remember { mutableStateOf("") }
    var stagedCommand by remember { mutableStateOf<String?>(null) }
    var pendingConfirmCommand by remember { mutableStateOf<String?>(null) }
    var blockedWarning by remember { mutableStateOf<String?>(null) }
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    fun tryExecute(cmd: String) {
        val trimmed = cmd.trim()
        if (trimmed.isBlank()) return
        when (TerminalSafetyGuard.evaluate(trimmed)) {
            SafetyCheckResult.BLOCKED -> blockedWarning = trimmed
            SafetyCheckResult.NEEDS_CONFIRMATION -> pendingConfirmCommand = trimmed
            SafetyCheckResult.SAFE -> {
                onExecuteCommand(trimmed)
                stagedCommand = null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LiquidGlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 18.dp,
            contentPadding = PaddingValues(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiquidGlassStatusChip(
                    "Termux",
                    if (termuxConnected) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED
                )
                LiquidGlassStatusChip(
                    "Root",
                    if (isRooted) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED
                )
                LiquidGlassStatusChip(
                    "AI",
                    if (aiConnected) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LiquidGlassButton(
                    text = "Auto Setup",
                    icon = Icons.Rounded.Bolt,
                    onClick = onAutoSetupTermux,
                    modifier = Modifier.weight(1.2f)
                )
                LiquidGlassButton(
                    text = "Check Status",
                    icon = Icons.Rounded.Verified,
                    isPrimary = false,
                    onClick = onCheckStatus,
                    modifier = Modifier.weight(1.1f)
                )
                LiquidGlassButton(
                    text = "Clear",
                    icon = Icons.Rounded.DeleteSweep,
                    isPrimary = false,
                    onClick = onClearLogs,
                    modifier = Modifier.weight(0.8f)
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xE60B0F1A), RoundedCornerShape(20.dp))
                .border(1.2.dp, palette.glowPrimary.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = ">_ Termux Console (Non-Interactive API)",
                    color = Color(0xFF00E5FF),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${logs.size} entries",
                    color = Color(0xFF9AAEC9),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp
                )
            }
            Spacer(Modifier.height(8.dp))

            if (logs.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "$ Ready.\nSingle Tap SEND ENTER to stage command.\nLong Press SEND ENTER to execute safely.",
                        color = Color(0xFF8CA0BA),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(logs, key = { it.id }) { entry ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0x331E293B))
                                .padding(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "$ ${entry.command}",
                                    color = Color(0xFF38BDF8),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = timeFmt.format(Date(entry.timestampMillis)),
                                    color = Color(0xFF64748B),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = entry.output.ifBlank { "(no output)" },
                                color = if (entry.isError) Color(0xFFFF6B6B) else Color(0xFFE2E8F0),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val exitLabel = entry.exitCode?.let { "Exit: $it" } ?: "Status: ${entry.status}"
                                Text(
                                    text = exitLabel,
                                    color = if (entry.isError || (entry.exitCode != null && entry.exitCode != 0))
                                        Color(0xFFFF6B6B) else Color(0xFF10B981),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp
                                )
                                TextButton(
                                    onClick = { onSendOutputToAi(entry) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = Color(0xFF00E5FF),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "Send Output to AI",
                                        color = Color(0xFF00E5FF),
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!stagedCommand.isNullOrBlank()) {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 14.dp,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "Staged (Not Executed): $stagedCommand",
                    color = palette.textPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LiquidGlassInput(
                value = commandInput,
                onValueChange = { commandInput = it },
                placeholder = "Enter Termux command...",
                leadingIcon = Icons.Rounded.Terminal,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .height(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.horizontalGradient(listOf(palette.glowPrimary, palette.glowSecondary)))
                    .border(1.dp, palette.glassBorder, RoundedCornerShape(16.dp))
                    .combinedClickable(
                        onClick = {
                            if (commandInput.isNotBlank()) {
                                stagedCommand = commandInput.trim()
                            }
                        },
                        onLongClick = {
                            val target = commandInput.ifBlank { stagedCommand.orEmpty() }
                            tryExecute(target)
                        }
                    )
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("SEND", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    Text("ENTER", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        Text(
            text = "Single Tap = Stage Command in App  •  Long Press = Safety Check & Execute in Termux",
            color = palette.textSecondary,
            fontSize = 10.sp
        )
    }

    pendingConfirmCommand?.let { cmd ->
        LiquidGlassDialog(
            title = "Confirm Command Execution",
            onDismiss = { pendingConfirmCommand = null }
        ) {
            Text(
                text = "This command requires explicit confirmation before running:\n\n$cmd",
                color = palette.textPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LiquidGlassButton(
                    text = "Cancel",
                    isPrimary = false,
                    onClick = { pendingConfirmCommand = null },
                    modifier = Modifier.weight(1f)
                )
                LiquidGlassButton(
                    text = "Run Safely",
                    icon = Icons.Rounded.PlayArrow,
                    onClick = {
                        onExecuteCommand(cmd)
                        stagedCommand = null
                        pendingConfirmCommand = null
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    blockedWarning?.let { cmd ->
        LiquidGlassDialog(
            title = "Command Blocked",
            onDismiss = { blockedWarning = null }
        ) {
            Text(
                text = "For device safety, this destructive command is blocked:\n\n$cmd",
                color = palette.statusRed,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(12.dp))
            LiquidGlassButton(
                text = "Close",
                onClick = { blockedWarning = null },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
