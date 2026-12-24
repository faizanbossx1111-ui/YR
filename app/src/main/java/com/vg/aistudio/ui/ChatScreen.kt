package com.vg.aistudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vg.aistudio.data.AttachmentItem
import com.vg.aistudio.data.ChatMessage
import com.vg.aistudio.service.VoiceStatus

@Composable
fun ChatScreen(
    messages: List<ChatMessage>,
    isBusy: Boolean,
    latestAnalysis: Any?,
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
    val palette = LocalLiquidGlass.current
    val clipboard = LocalClipboardManager.current
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    LaunchedEffect(partialTranscript, voiceStatus) {
        if (voiceStatus == VoiceStatus.IDLE && partialTranscript.isNotBlank() && inputText.isBlank()) {
            inputText = partialTranscript
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Quick Action Top Bar
        LiquidGlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 16.dp,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LiquidGlassButton(
                    text = "Setup Termux",
                    icon = Icons.Rounded.Bolt,
                    onClick = onQuickSetupTermux,
                    modifier = Modifier.weight(1.1f)
                )
                LiquidGlassButton(
                    text = "Status",
                    icon = Icons.Rounded.Verified,
                    isPrimary = false,
                    onClick = onQuickCheckStatus,
                    modifier = Modifier.weight(0.9f)
                )
                LiquidGlassIconButton(
                    icon = Icons.Rounded.DeleteSweep,
                    contentDescription = "Clear Chat",
                    onClick = onClearChat,
                    size = 38.dp
                )
            }
        }

        // Chat Messages Area
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                val isUser = msg.isFromUser
                val bubbleShape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = 18.dp,
                    bottomStart = if (isUser) 18.dp else 4.dp,
                    bottomEnd = if (isUser) 4.dp else 18.dp
                )
                val bgColor = if (isUser) palette.bubbleUser else palette.bubbleAi

                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 310.dp)
                            .clip(bubbleShape)
                            .background(bgColor, bubbleShape)
                            .border(
                                width = 1.dp,
                                color = if (isUser) palette.glowPrimary.copy(alpha = 0.6f) else palette.glassBorder,
                                shape = bubbleShape
                            )
                            .padding(12.dp)
                    ) {
                        Text(
                            text = if (isUser) "You" else "VG AI",
                            color = if (isUser) palette.glowPrimary else palette.glowSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = msg.text,
                            color = palette.textPrimary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                        if (!isUser) {
                            Spacer(Modifier.height(8.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clickable { clipboard.setText(AnnotatedString(msg.text)) }
                                        .padding(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy", tint = palette.textSecondary, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Copy", color = palette.textSecondary, fontSize = 11.sp)
                                }
                                Row(
                                    modifier = Modifier
                                        .clickable { onSpeak(msg.text) }
                                        .padding(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.VolumeUp, contentDescription = "Speak", tint = palette.glowPrimary, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Speak", color = palette.glowPrimary, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }

            if (isBusy) {
                item {
                    LiquidGlassCard(
                        cornerRadius = 16.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = palette.glowPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Thinking...", color = palette.textSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Live Voice Transcript Banner
        if (voiceStatus == VoiceStatus.LISTENING || partialTranscript.isNotBlank()) {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 14.dp,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (partialTranscript.isNotBlank()) "🎤 $partialTranscript" else "🎤 Listening...",
                        color = palette.glowPrimary,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (voiceStatus == VoiceStatus.LISTENING) {
                        Text(
                            text = "Stop",
                            color = palette.statusRed,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable { onStopListening() }
                                .padding(horizontal = 6.dp)
                        )
                    }
                }
            }
        }

        // Bottom Input Bar with Attach, Mic & Send
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LiquidGlassIconButton(
                icon = Icons.Rounded.AttachFile,
                contentDescription = "Attach File",
                onClick = { onAttachTermuxLog() },
                size = 44.dp
            )
            LiquidGlassIconButton(
                icon = if (voiceStatus == VoiceStatus.LISTENING) Icons.Rounded.Stop else Icons.Rounded.Mic,
                contentDescription = "Voice Input",
                onClick = {
                    if (voiceStatus == VoiceStatus.LISTENING) onStopListening() else onStartListening()
                },
                size = 44.dp,
                tint = if (voiceStatus == VoiceStatus.LISTENING) palette.statusRed else palette.glowPrimary
            )
            LiquidGlassInput(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = "Ask VG AI anything...",
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(palette.glowPrimary, palette.glowSecondary)))
                    .border(1.dp, palette.glassBorder, RoundedCornerShape(16.dp))
                    .clickable(enabled = !isBusy && inputText.isNotBlank()) {
                        val toSend = inputText.trim()
                        inputText = ""
                        onSendMessage(toSend, emptyList())
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Send,
                    contentDescription = "Send",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
