package com.vg.aistudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vg.aistudio.data.SecureStore
import com.vg.aistudio.service.InstalledVoiceInfo
import com.vg.aistudio.service.VoiceGender
import com.vg.aistudio.service.VoiceLanguageOption

@Composable
fun SettingsScreen(
    secureStore: SecureStore,
    isRooted: Boolean,
    githubUsername: String?,
    installedVoices: List<String>,
    onVerifyGithub: (String) -> Unit,
    onSettingsChanged: () -> Unit,
    onTestVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onToggleKeepAlive: (Boolean) -> Unit,
    onToggleOverlay: (Boolean) -> Unit
) {
    val palette = LocalLiquidGlass.current

    var selectedTheme by remember { mutableStateOf(AppThemeMode.fromStorage(secureStore.getAppTheme())) }
    var geminiKey by remember { mutableStateOf(secureStore.getGeminiApiKey().orEmpty()) }
    var claudeKey by remember { mutableStateOf(secureStore.getClaudeApiKey().orEmpty()) }
    var deepseekKey by remember { mutableStateOf(secureStore.getDeepseekApiKey().orEmpty()) }
    var githubToken by remember { mutableStateOf(secureStore.getGithubToken().orEmpty()) }

    var voiceGender by remember { mutableStateOf(VoiceGender.MALE) }
    var voiceLanguage by remember { mutableStateOf(VoiceLanguageOption.AUTO) }
    var selectedVoiceName by remember { mutableStateOf(installedVoices.firstOrNull().orEmpty()) }
    var ttsPitch by remember { mutableFloatStateOf(secureStore.getTtsPitch()) }
    var ttsRate by remember { mutableFloatStateOf(secureStore.getTtsRate()) }
    var autoSpeak by remember { mutableStateOf(false) }

    var keepAlive by remember { mutableStateOf(false) }
    var overlayEnabled by remember { mutableStateOf(false) }

    val voiceItems = remember(installedVoices) {
        installedVoices.map { name ->
            InstalledVoiceInfo(
                name = name,
                localeTag = "",
                displayName = name,
                gender = VoiceGender.UNSPECIFIED
            )
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        // 1. 4-THEME SWITCHER
        item {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                strong = true,
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Palette, contentDescription = null, tint = palette.glowPrimary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("App Theme (Liquid Glass)", color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppThemeMode.entries.forEach { mode ->
                        val active = selectedTheme == mode
                        val shape = RoundedCornerShape(14.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(shape)
                                .background(
                                    if (active) Brush.horizontalGradient(listOf(palette.glowPrimary, palette.glowSecondary))
                                    else Brush.horizontalGradient(listOf(palette.glassSurfaceStrong, palette.glassSurface)),
                                    shape
                                )
                                .border(
                                    width = if (active) 1.5.dp else 1.dp,
                                    color = if (active) palette.glassBorder else palette.glassBorder.copy(alpha = 0.4f),
                                    shape = shape
                                )
                                .clickable {
                                    selectedTheme = mode
                                    secureStore.saveAppTheme(mode.storageValue)
                                    onSettingsChanged()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.displayName,
                                color = if (active) Color.White else palette.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 2. AI PROVIDERS & API KEYS
        item {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                strong = true,
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Key, contentDescription = null, tint = palette.glowPrimary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("AI Provider API Keys", color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(10.dp))
                LiquidGlassInput(
                    value = geminiKey,
                    onValueChange = { geminiKey = it },
                    placeholder = "Gemini API Key",
                    leadingIcon = Icons.Rounded.AutoAwesome
                )
                Spacer(Modifier.height(8.dp))
                LiquidGlassInput(
                    value = claudeKey,
                    onValueChange = { claudeKey = it },
                    placeholder = "Claude API Key",
                    leadingIcon = Icons.Rounded.Psychology
                )
                Spacer(Modifier.height(8.dp))
                LiquidGlassInput(
                    value = deepseekKey,
                    onValueChange = { deepseekKey = it },
                    placeholder = "DeepSeek API Key",
                    leadingIcon = Icons.Rounded.Memory
                )
                Spacer(Modifier.height(10.dp))
                LiquidGlassButton(
                    text = "Save Keys & Refresh Models",
                    icon = Icons.Rounded.Save,
                    onClick = {
                        secureStore.saveGeminiApiKey(geminiKey.trim().ifBlank { null })
                        secureStore.saveClaudeApiKey(claudeKey.trim().ifBlank { null })
                        secureStore.saveDeepseekApiKey(deepseekKey.trim().ifBlank { null })
                        onSettingsChanged()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 3. GITHUB INTEGRATION
        item {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                strong = true,
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Code, contentDescription = null, tint = palette.glowPrimary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("GitHub Connection", color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                    LiquidGlassStatusChip(
                        label = if (githubUsername != null) "@$githubUsername" else "DISCONNECTED",
                        state = if (githubUsername != null) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED
                    )
                }
                Spacer(Modifier.height(10.dp))
                LiquidGlassInput(
                    value = githubToken,
                    onValueChange = { githubToken = it },
                    placeholder = "GitHub Personal Access Token (PAT)",
                    leadingIcon = Icons.Rounded.Lock
                )
                Spacer(Modifier.height(10.dp))
                LiquidGlassButton(
                    text = "Verify GitHub Token",
                    icon = Icons.Rounded.Verified,
                    onClick = { onVerifyGithub(githubToken.trim()) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 4. VOICE & TTS SETTINGS CARD (From Phase 6)
        item {
            VoiceTtsSettingsCard(
                installedVoices = voiceItems,
                selectedGender = voiceGender,
                selectedVoiceName = selectedVoiceName,
                selectedLanguage = voiceLanguage,
                pitch = ttsPitch,
                speechRate = ttsRate,
                autoSpeakEnabled = autoSpeak,
                onGenderChange = { voiceGender = it },
                onVoiceSelected = { selectedVoiceName = it },
                onLanguageSelected = { voiceLanguage = it },
                onPitchChange = {
                    ttsPitch = it
                    secureStore.saveTtsPitch(it)
                    onSettingsChanged()
                },
                onSpeechRateChange = {
                    ttsRate = it
                    secureStore.saveTtsRate(it)
                    onSettingsChanged()
                },
                onAutoSpeakChange = { autoSpeak = it },
                onTestVoice = onTestVoice,
                onStopVoice = onStopVoice
            )
        }

        // 5. SYSTEM SERVICES (Root, Keep Alive, Floating Overlay)
        item {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                strong = true,
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("System & Services", color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    LiquidGlassStatusChip(
                        label = if (isRooted) "ROOT OK" else "NO ROOT",
                        state = if (isRooted) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED
                    )
                }
                Spacer(Modifier.height(10.dp))
                LiquidGlassSwitch(
                    title = "Keep Alive Service",
                    subtitle = "Keep VG AI Studio active in background",
                    checked = keepAlive,
                    onCheckedChange = {
                        keepAlive = it
                        onToggleKeepAlive(it)
                    },
                    icon = Icons.Rounded.Bolt
                )
                Spacer(Modifier.height(8.dp))
                LiquidGlassSwitch(
                    title = "Floating Overlay",
                    subtitle = "Show floating assistant bubble over apps",
                    checked = overlayEnabled,
                    onCheckedChange = {
                        overlayEnabled = it
                        onToggleOverlay(it)
                    },
                    icon = Icons.Rounded.Layers
                )
            }
        }
    }
}
