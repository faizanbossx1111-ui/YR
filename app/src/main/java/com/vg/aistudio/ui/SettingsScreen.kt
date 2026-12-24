package com.vg.aistudio.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vg.aistudio.data.AiProvider
import com.vg.aistudio.data.SecureStore
import com.vg.aistudio.data.ThinkingLevel
import com.vg.aistudio.service.InstalledVoiceOption

@Composable
fun SettingsScreen(
    secureStore: SecureStore,
    isRooted: Boolean,
    githubUsername: String?,
    installedVoices: List<InstalledVoiceOption>,
    onVerifyGithub: (String) -> Unit,
    onSettingsChanged: () -> Unit,
    onTestVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onToggleKeepAlive: (Boolean) -> Unit,
    onToggleOverlay: (Boolean) -> Unit
) {
    val context = LocalContext.current

    var geminiKey by remember { mutableStateOf(secureStore.getGeminiApiKey().orEmpty()) }
    var claudeKey by remember { mutableStateOf(secureStore.getClaudeApiKey().orEmpty()) }
    var deepSeekKey by remember { mutableStateOf(secureStore.getDeepseekApiKey().orEmpty()) }
    var githubToken by remember { mutableStateOf(secureStore.getGithubToken().orEmpty()) }

    var activeProvider by remember { mutableStateOf(AiProvider.fromStorageValue(secureStore.getActiveProvider())) }
    var thinkingLevel by remember { mutableStateOf(ThinkingLevel.fromStorageValue(secureStore.getThinkingLevel())) }
    var responseLanguage by remember { mutableStateOf(secureStore.getResponseLanguage()) }

    var autoSpeak by remember { mutableStateOf(secureStore.getAutoSpeak()) }
    var autoRunSafe by remember { mutableStateOf(secureStore.getAutoRunSafeCommands()) }
    var autoFixLoop by remember { mutableStateOf(secureStore.getAutoFixLoop()) }
    var rootMode by remember { mutableStateOf(secureStore.getRootMode()) }
    var keepAlive by remember { mutableStateOf(secureStore.getKeepAlive()) }
    var overlayEnabled by remember { mutableStateOf(secureStore.getOverlayEnabled()) }
    var safetyBlocker by remember { mutableStateOf(secureStore.getSafetyBlocker()) }

    var ttsPitch by remember { mutableStateOf(secureStore.getTtsPitch()) }
    var ttsRate by remember { mutableStateOf(secureStore.getTtsRate()) }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            VgCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Multi-AI Keys & Model Settings", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    OutlinedTextField(
                        value = geminiKey,
                        onValueChange = { geminiKey = it },
                        label = { Text("Gemini API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = claudeKey,
                        onValueChange = { claudeKey = it },
                        label = { Text("Claude API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = deepSeekKey,
                        onValueChange = { deepSeekKey = it },
                        label = { Text("DeepSeek API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AiProvider.entries.forEach { provider ->
                            FilterChip(
                                selected = activeProvider == provider,
                                onClick = {
                                    activeProvider = provider
                                    secureStore.saveActiveProvider(provider.storageValue)
                                    onSettingsChanged()
                                },
                                label = { Text(provider.name, fontSize = 11.sp) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThinkingLevel.entries.forEach { level ->
                            FilterChip(
                                selected = thinkingLevel == level,
                                onClick = {
                                    thinkingLevel = level
                                    secureStore.saveThinkingLevel(level.storageValue)
                                    onSettingsChanged()
                                },
                                label = { Text(level.name, fontSize = 11.sp) }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("hi" to "Hindi", "en" to "English", "auto" to "Auto").forEach { (code, label) ->
                            FilterChip(
                                selected = responseLanguage == code,
                                onClick = {
                                    responseLanguage = code
                                    secureStore.saveResponseLanguage(code)
                                    onSettingsChanged()
                                },
                                label = { Text(label, fontSize = 11.sp) }
                            )
                        }
                    }
                    VgGlowButton(
                        text = "Save AI Keys",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            secureStore.saveGeminiApiKey(geminiKey.trim().ifBlank { null })
                            secureStore.saveClaudeApiKey(claudeKey.trim().ifBlank { null })
                            secureStore.saveDeepseekApiKey(deepSeekKey.trim().ifBlank { null })
                            onSettingsChanged()
                        }
                    )
                }
            }
        }

        item {
            VgCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("GitHub PAT", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    OutlinedTextField(
                        value = githubToken,
                        onValueChange = { githubToken = it },
                        label = { Text("Personal Access Token") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!githubUsername.isNullOrBlank()) {
                        Text("Connected: @$githubUsername", fontSize = 12.sp, color = MaterialTheme.colorScheme.tertiary)
                    }
                    VgGlowButton(
                        text = "Save & Verify GitHub",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onVerifyGithub(githubToken.trim()) }
                    )
                }
            }
        }

        item {
            VgCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Voice & TTS", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text("Pitch: ${"%.2f".format(ttsPitch)}", fontSize = 12.sp)
                    Slider(
                        value = ttsPitch,
                        onValueChange = {
                            ttsPitch = it
                            secureStore.saveTtsPitch(it)
                            onSettingsChanged()
                        },
                        valueRange = 0.6f..1.6f
                    )
                    Text("Speech Rate: ${"%.2f".format(ttsRate)}", fontSize = 12.sp)
                    Slider(
                        value = ttsRate,
                        onValueChange = {
                            ttsRate = it
                            secureStore.saveTtsRate(it)
                            onSettingsChanged()
                        },
                        valueRange = 0.6f..1.6f
                    )
                    Text("Installed Voices: ${installedVoices.size}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VgGlowButton(text = "Test Voice", onClick = onTestVoice)
                        OutlinedButton(onClick = onStopVoice) { Text("Stop") }
                    }
                }
            }
        }

        item {
            VgCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Toggles", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    ToggleRow("Auto-Speak Replies", autoSpeak) {
                        autoSpeak = it; secureStore.saveAutoSpeak(it); onSettingsChanged()
                    }
                    ToggleRow("Auto-Run Safe Commands", autoRunSafe) {
                        autoRunSafe = it; secureStore.saveAutoRunSafeCommands(it); onSettingsChanged()
                    }
                    ToggleRow("Auto-Fix Loop", autoFixLoop) {
                        autoFixLoop = it; secureStore.saveAutoFixLoop(it); onSettingsChanged()
                    }
                    ToggleRow("Root Mode (${if (isRooted) "Rooted" else "Not rooted"})", rootMode && isRooted) {
                        rootMode = it && isRooted; secureStore.saveRootMode(rootMode); onSettingsChanged()
                    }
                    ToggleRow("Keep Alive Service", keepAlive) {
                        keepAlive = it; secureStore.saveKeepAlive(it); onToggleKeepAlive(it)
                    }
                    ToggleRow("Floating Overlay Bubble", overlayEnabled) {
                        overlayEnabled = it; secureStore.saveOverlayEnabled(it); onToggleOverlay(it)
                    }
                    ToggleRow("Command Safety Blocker", safetyBlocker) {
                        safetyBlocker = it; secureStore.saveSafetyBlocker(it); onSettingsChanged()
                    }
                }
            }
        }

        item {
            VgCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Permissions Center", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val list = mutableListOf(Manifest.permission.RECORD_AUDIO)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                list.add(Manifest.permission.POST_NOTIFICATIONS)
                                list.add(Manifest.permission.READ_MEDIA_IMAGES)
                                list.add(Manifest.permission.READ_MEDIA_VIDEO)
                            }
                            permLauncher.launch(list.toTypedArray())
                        }
                    ) { Text("Grant Mic / Media / Notifications") }
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                            context.startActivity(intent)
                        }
                    ) { Text("Grant Overlay Permission") }
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val pm = context.getSystemService(PowerManager::class.java)
                            if (pm != null && !pm.isIgnoringBatteryOptimizations(context.packageName)) {
                                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                                context.startActivity(intent)
                            }
                        }
                    ) { Text("Ignore Battery Optimization") }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 13.sp)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
