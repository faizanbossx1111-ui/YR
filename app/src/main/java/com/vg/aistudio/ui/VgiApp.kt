package com.vg.aistudio.ui

import android.Manifest
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.vg.aistudio.ai.*
import com.vg.aistudio.bridge.*
import com.vg.aistudio.data.AttachmentItem
import com.vg.aistudio.data.ChatMessage
import com.vg.aistudio.data.SecureStore
import com.vg.aistudio.service.AgentForegroundService
import com.vg.aistudio.service.FloatingOverlayService
import com.vg.aistudio.service.VoiceGender
import com.vg.aistudio.service.VoiceLanguageOption
import com.vg.aistudio.service.VoiceManager
import kotlinx.coroutines.launch
import java.util.UUID

private enum class StudioTab(val id: String, val label: String) {
    CHAT("chat", "AI Chat"),
    TERMINAL("terminal", "Terminal"),
    FILES_GIT("files_git", "Files & Git"),
    SETTINGS("settings", "Settings")
}

@Composable
fun VgiApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val secureStore = remember { SecureStore(context) }
    val termuxBridge = remember { TermuxBridge(context) }
    val githubClient = remember { GitHubClient(secureStore) }
    val autoModelManager = remember { AutoModelManager() }
    val aiRouter = remember { AiRouter(context) }
    val voiceManager = remember { VoiceManager(context) }

    DisposableEffect(Unit) {
        onDispose { voiceManager.shutdown() }
    }

    var currentTab by remember { mutableStateOf(StudioTab.CHAT) }
    var themeMode by remember { mutableStateOf(AppThemeMode.fromStorage(secureStore.getAppTheme())) }

    var autoModelEnabled by remember { mutableStateOf(true) }
    var activeProvider by remember { mutableStateOf(AiProviderType.GEMINI) }
    var activeModelId by remember { mutableStateOf(secureStore.getActiveGeminiModel()) }
    val providerStatuses by autoModelManager.statuses.collectAsState()

    var aiConnState by remember { mutableStateOf(ConnectionState.CHECKING) }
    var githubConnState by remember { mutableStateOf(ConnectionState.CHECKING) }
    var termuxConnState by remember { mutableStateOf(ConnectionState.CHECKING) }
    var isRooted by remember { mutableStateOf(false) }

    var messages by remember {
        mutableStateOf(
            listOf(
                ChatMessage(
                    id = UUID.randomUUID().toString(),
                    text = "VG AI Studio ready. Configure API keys in Settings or start coding.",
                    isFromUser = false,
                    timestampMillis = System.currentTimeMillis()
                )
            )
        )
    }
    var isAiBusy by remember { mutableStateOf(false) }
    var pendingAttachments by remember { mutableStateOf<List<AttachmentItem>>(emptyList()) }

    val voiceStatus by voiceManager.status.collectAsState()
    val partialTranscript by voiceManager.partialTranscript.collectAsState()
    val recognizedText by voiceManager.recognizedText.collectAsState()
    val installedVoices by voiceManager.installedVoices.collectAsState()
    var voiceLanguage by remember { mutableStateOf(VoiceLanguageOption.AUTO) }
    var ttsPitch by remember { mutableFloatStateOf(secureStore.getTtsPitch()) }
    var ttsRate by remember { mutableFloatStateOf(secureStore.getTtsRate()) }
    var autoSpeakEnabled by remember { mutableStateOf(false) }

    var terminalLogs by remember { mutableStateOf<List<TerminalLogItem>>(emptyList()) }

    var githubUsername by remember { mutableStateOf(secureStore.getGithubUsername()) }
    var githubError by remember { mutableStateOf<String?>(null) }
    var repos by remember { mutableStateOf<List<GitHubRepository>>(emptyList()) }
    var gitStatusMessage by remember { mutableStateOf("Checking GitHub...") }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) voiceManager.startListening(voiceLanguage)
        else Toast.makeText(context, "Microphone permission required for voice input.", Toast.LENGTH_SHORT).show()
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
            pendingAttachments = pendingAttachments + AttachmentItem(
                uri = uri.toString(),
                displayName = uri.lastPathSegment ?: "attachment",
                mimeType = mime,
                sizeBytes = null
            )
            Toast.makeText(context, "Attachment added ($mime)", Toast.LENGTH_SHORT).show()
        }
    }

    fun refreshAiHealth() {
        scope.launch {
            aiConnState = ConnectionState.CHECKING
            val keys = mapOf(
                AiProviderType.GEMINI to secureStore.getGeminiApiKey().orEmpty(),
                AiProviderType.CLAUDE to secureStore.getClaudeApiKey().orEmpty(),
                AiProviderType.DEEPSEEK to secureStore.getDeepseekApiKey().orEmpty()
            )
            val preferred = mapOf(
                AiProviderType.GEMINI to secureStore.getActiveGeminiModel(),
                AiProviderType.CLAUDE to "",
                AiProviderType.DEEPSEEK to ""
            )
            autoModelManager.refreshAllProviders(keys, preferred)
            val anyValid = autoModelManager.statuses.value.values.any { it.isUsable }
            aiConnState = if (anyValid) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED

            if (autoModelEnabled) {
                val best = autoModelManager.selectCandidatesForRequest(
                    requiredCapabilities = setOf(RequestCapability.TEXT),
                    autoModeEnabled = true,
                    manualProvider = activeProvider,
                    manualModelId = activeModelId
                ).firstOrNull()
                if (best != null) {
                    activeProvider = best.first
                    activeModelId = best.second
                }
            }
        }
    }

    fun refreshTermuxAndRoot() {
        scope.launch {
            termuxConnState = ConnectionState.CHECKING
            val installed = runCatching { termuxBridge.checkAvailability().toString().contains("true", ignoreCase = true) || termuxBridge.checkAvailability().toString().contains("available", ignoreCase = true) }.getOrDefault(false)
            termuxConnState = if (installed) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED
            isRooted = runCatching { RootHelper(secureStore).isRooted() }.getOrDefault(false)
        }
    }

    fun verifyGithubConnection(newToken: String? = null) {
        if (newToken != null) secureStore.saveGithubToken(newToken.ifBlank { null })
        scope.launch {
            githubConnState = ConnectionState.CHECKING
            when (val res = githubClient.verifyToken()) {
                is GitHubResult.Success -> {
                    githubUsername = res.data.username
                    githubError = null
                    secureStore.saveGithubUsername(res.data.username)
                    githubConnState = ConnectionState.CONNECTED
                    gitStatusMessage = "Connected as @${res.data.username}"
                }
                is GitHubResult.Failure -> {
                    githubUsername = null
                    githubError = res.message
                    githubConnState = ConnectionState.DISCONNECTED
                    gitStatusMessage = "GitHub Error: ${res.message}"
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        refreshAiHealth()
        refreshTermuxAndRoot()
        verifyGithubConnection()
    }

    fun runTermuxCommand(command: String) {
        scope.launch {
            val id = UUID.randomUUID().toString()
            terminalLogs = terminalLogs + TerminalLogItem(
                id = id,
                command = command,
                output = "Running in Termux...",
                status = "RUNNING"
            )
            val result = runCatching { termuxBridge.executeCommand(command) }
            terminalLogs = terminalLogs.map { item ->
                if (item.id == id) {
                    result.fold(
                        onSuccess = {
                            item.copy(output = it.toString(), isError = false, exitCode = 0, status = "DONE")
                        },
                        onFailure = { err ->
                            item.copy(
                                output = err.localizedMessage ?: "Execution failed.",
                                isError = true,
                                exitCode = -1,
                                status = "ERROR"
                            )
                        }
                    )
                } else item
            }
            refreshTermuxAndRoot()
        }
    }

    val navItems = remember {
        listOf(
            VgNavItem(StudioTab.CHAT.id, StudioTab.CHAT.label, Icons.Rounded.Chat),
            VgNavItem(StudioTab.TERMINAL.id, StudioTab.TERMINAL.label, Icons.Rounded.Terminal),
            VgNavItem(StudioTab.FILES_GIT.id, StudioTab.FILES_GIT.label, Icons.Rounded.FolderCopy),
            VgNavItem(StudioTab.SETTINGS.id, StudioTab.SETTINGS.label, Icons.Rounded.Settings)
        )
    }

    VGAIStudioTheme(themeMode = themeMode) {
        LiquidGlassBackground {
            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
                    Column {
                        VgLiquidGlassHeader(
                            aiState = aiConnState,
                            githubState = githubConnState,
                            termuxState = termuxConnState,
                            onSettingsClick = { currentTab = StudioTab.SETTINGS }
                        )
                        Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)) {
                            HeaderModelSelector(
                                autoModeEnabled = autoModelEnabled,
                                activeProvider = activeProvider,
                                activeModelId = activeModelId,
                                providerStatuses = providerStatuses,
                                onSelectModel = { provider, modelId ->
                                    autoModelEnabled = false
                                    activeProvider = provider
                                    activeModelId = modelId
                                    if (provider == AiProviderType.GEMINI) {
                                        secureStore.saveActiveGeminiModel(modelId)
                                    }
                                },
                                onRetryProvider = { refreshAiHealth() }
                            )
                        }
                    }
                },
                bottomBar = {
                    LiquidGlassNavigation(
                        items = navItems,
                        selectedId = currentTab.id,
                        onSelect = { id ->
                            currentTab = StudioTab.entries.first { it.id == id }
                        }
                    )
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    when (currentTab) {
                        StudioTab.CHAT -> ChatScreen(
                            messages = messages,
                            isBusy = isAiBusy,
                            latestAnalysis = null,
                            voiceStatus = voiceStatus,
                            partialTranscript = partialTranscript.ifBlank { recognizedText },
                            onSendMessage = { text, attachments ->
                                val allAttachments = pendingAttachments + attachments
                                pendingAttachments = emptyList()
                                messages = messages + ChatMessage(
                                    id = UUID.randomUUID().toString(),
                                    text = text,
                                    isFromUser = true,
                                    timestampMillis = System.currentTimeMillis()
                                )
                                isAiBusy = true
                                scope.launch {
                                    val requiredCaps = mutableSetOf(RequestCapability.TEXT)
                                    if (allAttachments.any { it.mimeType.startsWith("image/") }) {
                                        requiredCaps.add(RequestCapability.IMAGE)
                                    }
                                    val candidates = autoModelManager.selectCandidatesForRequest(
                                        requiredCapabilities = requiredCaps,
                                        autoModeEnabled = autoModelEnabled,
                                        manualProvider = activeProvider,
                                        manualModelId = activeModelId
                                    )
                                    val replyText = if (candidates.isEmpty()) {
                                        "No valid AI provider available. Please check your API keys in Settings."
                                    } else {
                                        val chosen = candidates.first()
                                        activeProvider = chosen.first
                                        activeModelId = chosen.second
                                        runCatching {
                                            aiRouter.generate(prompt = text).toString()
                                        }.getOrElse { "Error from ${chosen.first.displayName} (${chosen.second}): ${it.localizedMessage}" }
                                    }
                                    messages = messages + ChatMessage(
                                        id = UUID.randomUUID().toString(),
                                        text = "[${activeProvider.displayName} • $activeModelId]\n$replyText",
                                        isFromUser = false,
                                        timestampMillis = System.currentTimeMillis()
                                    )
                                    if (autoSpeakEnabled) voiceManager.speak(replyText)
                                    isAiBusy = false
                                }
                            },
                            onClearChat = { messages = emptyList() },
                            onAttachTermuxLog = {
                                filePickerLauncher.launch(arrayOf("*/*"))
                                null
                            },
                            onRunSuggestedCommand = { cmd ->
                                currentTab = StudioTab.TERMINAL
                                runTermuxCommand(cmd)
                            },
                            onDismissAnalysis = {},
                            onStartListening = {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            },
                            onStopListening = { voiceManager.stopListening() },
                            onSpeak = { voiceManager.speak(it) },
                            onQuickSetupTermux = {
                                currentTab = StudioTab.TERMINAL
                                runTermuxCommand("pkg update -y && pkg install -y git python nodejs")
                            },
                            onQuickCheckStatus = {
                                refreshAiHealth()
                                refreshTermuxAndRoot()
                                verifyGithubConnection()
                            }
                        )

                        StudioTab.TERMINAL -> AdvancedTerminalScreen(
                            termuxConnected = termuxConnState == ConnectionState.CONNECTED,
                            isRooted = isRooted,
                            aiConnected = aiConnState == ConnectionState.CONNECTED,
                            logs = terminalLogs,
                            onAutoSetupTermux = {
                                runTermuxCommand("pkg update -y && pkg install -y git python nodejs")
                            },
                            onCheckStatus = { refreshTermuxAndRoot() },
                            onClearLogs = { terminalLogs = emptyList() },
                            onExecuteCommand = { cmd -> runTermuxCommand(cmd) },
                            onSendOutputToAi = { entry ->
                                val prompt = "Analyze this Termux output and suggest a safe fix:\nCommand: ${entry.command}\nExit: ${entry.exitCode}\nOutput:\n${entry.output}"
                                messages = messages + ChatMessage(
                                    id = UUID.randomUUID().toString(),
                                    text = prompt,
                                    isFromUser = true,
                                    timestampMillis = System.currentTimeMillis()
                                )
                                currentTab = StudioTab.CHAT
                            }
                        )

                        StudioTab.FILES_GIT -> FilesGitScreen(
                            githubUsername = githubUsername,
                            repos = repos,
                            workflowRuns = emptyList(),
                            statusMessage = githubError?.let { "Error: $it" } ?: gitStatusMessage,
                            onRefreshRepos = {
                                scope.launch {
                                    when (val res = githubClient.listRepos()) {
                                        is GitHubResult.Success -> {
                                            repos = res.data
                                            gitStatusMessage = "Loaded ${res.data.size} repos."
                                        }
                                        is GitHubResult.Failure -> {
                                            githubConnState = ConnectionState.DISCONNECTED
                                            gitStatusMessage = res.message
                                        }
                                    }
                                }
                            },
                            onCreateRepo = { name, desc, priv ->
                                scope.launch {
                                    when (val res = githubClient.createRepo(name, desc, priv)) {
                                        is GitHubResult.Success -> {
                                            repos = listOf(res.data) + repos
                                            gitStatusMessage = "Created ${res.data.fullName}"
                                        }
                                        is GitHubResult.Failure -> gitStatusMessage = res.message
                                    }
                                }
                            },
                            onEnablePages = { owner, repo, branch ->
                                scope.launch {
                                    when (val res = githubClient.enablePages(owner, repo, branch)) {
                                        is GitHubResult.Success -> gitStatusMessage = "Pages enabled: ${res.data.url ?: "building"}"
                                        is GitHubResult.Failure -> gitStatusMessage = res.message
                                    }
                                }
                            },
                            onTriggerWorkflow = { owner, repo, file, branch ->
                                scope.launch {
                                    when (val res = githubClient.triggerWorkflow(owner, repo, file, branch)) {
                                        is GitHubResult.Success -> gitStatusMessage = "Workflow triggered: $file"
                                        is GitHubResult.Failure -> gitStatusMessage = res.message
                                    }
                                }
                            },
                            onLoadRuns = { owner, repo ->
                                scope.launch {
                                    when (val res = githubClient.getWorkflowRuns(owner, repo)) {
                                        is GitHubResult.Success -> gitStatusMessage = "Loaded ${res.data.size} workflow runs."
                                        is GitHubResult.Failure -> gitStatusMessage = res.message
                                    }
                                }
                            },
                            onPushFile = { owner, repo, branch, path, content, msg ->
                                scope.launch {
                                    when (val res = githubClient.pushFile(owner, repo, branch, path, content, msg)) {
                                        is GitHubResult.Success -> gitStatusMessage = "Pushed $path (${res.data.sha.take(7)})"
                                        is GitHubResult.Failure -> gitStatusMessage = res.message
                                    }
                                }
                            }
                        )

                        StudioTab.SETTINGS -> SettingsScreen(
                            secureStore = secureStore,
                            isRooted = isRooted,
                            githubUsername = githubUsername,
                            installedVoices = installedVoices.map { it.displayName },
                            onVerifyGithub = { token -> verifyGithubConnection(token) },
                            onSettingsChanged = {
                                themeMode = AppThemeMode.fromStorage(secureStore.getAppTheme())
                                ttsPitch = secureStore.getTtsPitch()
                                ttsRate = secureStore.getTtsRate()
                                voiceManager.currentPitch = ttsPitch
                                voiceManager.currentSpeechRate = ttsRate
                                refreshAiHealth()
                            },
                            onTestVoice = { voiceManager.testVoice(voiceLanguage) },
                            onStopVoice = { voiceManager.stopSpeaking() },
                            onToggleKeepAlive = { enabled ->
                                if (enabled) AgentForegroundService.start(context, "VG AI Studio Active")
                                else AgentForegroundService.stop(context)
                            },
                            onToggleOverlay = { enabled ->
                                if (enabled) FloatingOverlayService.start(context)
                                else FloatingOverlayService.stop(context)
                            }
                        )
                    }
                }
            }
        }
    }
}
