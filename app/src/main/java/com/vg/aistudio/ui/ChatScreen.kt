package com.vg.aistudio.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vg.aistudio.ai.TermuxAnalysis
import com.vg.aistudio.data.AttachmentItem
import com.vg.aistudio.data.ChatMessage
import com.vg.aistudio.service.VoiceStatus

@Composable
fun ChatScreen(
    messages: List<ChatMessage>,
    isBusy: Boolean,
    latestAnalysis: TermuxAnalysis?,
    voiceStatus: VoiceStatus,
    partialTranscript: String,
    onSendMessage: (String, List<AttachmentItem>) -> Unit,
    onClearChat: () -> Unit,
    onAttachTermuxLog: () -> AttachmentItem?,
    onRunSuggestedCommand: (String) -> Unit,
    onDismissAnalysis: () -> Unit,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onSpeak: (String) -> Unit,
    onQuickSetupTermux: () -> Unit,
    onQuickCheckStatus: () -> Unit
) {
    val context = LocalContext.current
    var inputText by remember { mutableStateOf("") }
    var attachments by remember { mutableStateOf<List<AttachmentItem>>(emptyList()) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
            var name = "attachment"
            var size: Long? = null
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                    if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                }
            }
            attachments = attachments + AttachmentItem(uri.toString(), name, mime, size)
        }
    }

    LaunchedEffect(partialTranscript) {
        if (partialTranscript.isNotBlank() && voiceStatus.isListening) {
            inputText = partialTranscript
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
        // Quick action chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VgActionChip("Setup Termux", onQuickSetupTermux)
            VgActionChip("Check Status", onQuickCheckStatus)
            VgActionChip("Clear Chat", onClearChat)
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Smart Termux Loop Card
        if (latestAnalysis != null) {
            VgCard(
                borderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "Termux AI Analysis · ${latestAnalysis.provider.name}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = latestAnalysis.explanation, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val fixCmd = latestAnalysis.fixCommand
                        if (!fixCmd.isNullOrBlank()) {
                            VgGlowButton(
                                text = "Fix & Retry",
                                onClick = { onRunSuggestedCommand(fixCmd) }
                            )
                        }
                        TextButton(onClick = onDismissAnalysis) { Text("Dismiss") }
                    }
                }
            }
        }

        // Messages list
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                ChatBubble(message = msg, onSpeak = { onSpeak(msg.text) })
            }
            if (isBusy) {
                item {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("Thinking...", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        // Attachment preview chips
        if (attachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                attachments.forEachIndexed { idx, item ->
                    VgActionChip("${item.displayName} ×") {
                        attachments = attachments.toMutableList().also { it.removeAt(idx) }
                    }
                }
            }
        }

        // Composer bar
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TextButton(onClick = { filePicker.launch(arrayOf("image/*", "video/*", "text/*", "application/pdf")) }) {
                Text("+", fontSize = 18.sp)
            }
            TextButton(onClick = {
                onAttachTermuxLog()?.let { attachments = attachments + it }
            }) {
                Text("Log", fontSize = 11.sp)
            }
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text(if (voiceStatus.isListening) "Listening..." else "Ask VG AI Studio...", fontSize = 13.sp) },
                modifier = Modifier.weight(1f),
                maxLines = 4,
                shape = RoundedCornerShape(12.dp)
            )
            TextButton(onClick = {
                if (voiceStatus.isListening) onStopListening() else onStartListening()
            }) {
                Text(if (voiceStatus.isListening) "Stop" else "Mic", fontSize = 11.sp)
            }
            VgGlowButton(
                text = "Send",
                enabled = !isBusy && (inputText.isNotBlank() || attachments.isNotEmpty()),
                onClick = {
                    val prompt = inputText.trim()
                    val attached = attachments
                    inputText = ""
                    attachments = emptyList()
                    onSendMessage(prompt, attached)
                }
            )
        }
    }
}

@Composable
private fun ChatBubble(message: ChatMessage, onSpeak: () -> Unit) {
    val alignment = if (message.isFromUser) Alignment.End else Alignment.Start
    val bgColor = if (message.isFromUser) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = alignment) {
        Surface(
            color = bgColor,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                Text(text = message.text, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                if (message.attachments.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Attached: ${message.attachments.joinToString { it.displayName }}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!message.isFromUser) {
                    Spacer(modifier = Modifier.height(4.dp))
                    TextButton(
                        onClick = onSpeak,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text("Speak", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
