package com.vg.aistudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.vg.aistudio.ai.AiCallResult
import com.vg.aistudio.ai.AiRouter
import com.vg.aistudio.ai.TermuxAnalysis
import com.vg.aistudio.bridge.*
import com.vg.aistudio.data.*
import com.vg.aistudio.service.AgentForegroundService
import com.vg.aistudio.service.FloatingOverlayService
import com.vg.aistudio.service.VoiceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private enum class StudioTab(val label: String) {
    CHAT("AI Chat"),
    TERMINAL("Terminal"),
    FILES("Files & Git"),
    SETTINGS("Settings")
}

@Composable
fun VgiApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val secureStore = remember { SecureStore(context) }
    val aiRouter = remember { AiRouter(context, secureStore) }
    val termuxBridge = remember { TermuxBridge(context, secureStore) }
    val rootHelper = remember { RootHelper(secureStore) }
    val githubClient = remember { GitHubClient(secureStore) }
    val voiceManager: VoiceManager? = remember { null }

    var activeTab by remember { mutableStateOf(StudioTab.CHAT) }
    var messages by remember {
        mutableStateOf(
            listOf(
                ChatMessage(
                    id = UUID.randomUUID().toString(),
                    text = "Welcome to VG AI Studio. Add your API keys in Settings or ask anything.",
                    isFromUser = false,
                    timestampMillis = System.currentTimeMillis()
                )
            )
        )
    }
    var terminalEntries by remember { mutableStateOf<List<TerminalEntry>>(emptyList()) }
    var latestAnalysis by remember { mutableStateOf<TermuxAnalysis?>(null) }
    var isAiBusy by remember { mutableStateOf(false) }
    var isTermuxRunning by remember { mutableStateOf(false) }
    var isRooted by remember { mutableStateOf(false) }
    var termuxReady by remember { mutableStateOf(false) }
    var githubUsername by remember { mutableStateOf(secureStore.getGithubUsername()) }
    var repos by remember { mutableStateOf<List<GitHubRepository>>(emptyList()) }
    var workflowRuns by remember { mutableStateOf<List<GitHubWorkflowRun>>(emptyList()) }
    var gitStatusMessage by remember { mutableStateOf("") }
    var settingsTick by remember { mutableIntStateOf(0) }
    var themeMode by remember { mutableStateOf(AppThemeMode.fromStorage(secureStore.getAppTheme())) }

    val voiceStatus by (voiceManager?.state?.collectAsState() ?: remember { mutableStateOf(com.vg.aistudio.service.VoiceStatus()) })
    val partialTranscript by (voiceManager?.partialTranscripts?.collectAsState(initial = "") ?: remember { mutableStateOf("") })
    val installedVoices by (voiceManager?.installedVoices?.collectAsState() ?: remember { mutableStateOf(emptyList()) })

    val activeProvider = remember(settingsTick) { AiProvider.fromStorageValue(secureStore.getActiveProvider()) }
    val thinkingLevel = remember(settingsTick) { ThinkingLevel.fromStorageValue(secureStore.getThinkingLevel()) }
    val activeModel = remember(settingsTick, activeProvider) {
        when (activeProvider) {
            AiProvider.GEMINI -> secureStore.getActiveGeminiModel()
            AiProvider.CLAUDE -> secureStore.getActiveClaudeModel()
            AiProvider.DEEPSEEK -> secureStore.getActiveDeepSeekModel()
        }
    }
    val aiReady = remember(settingsTick, activeProvider) {
        when (activeProvider) {
            AiProvider.GEMINI -> !secureStore.getGeminiApiKey().isNullOrBlank()
            AiProvider.CLAUDE -> !secureStore.getClaudeApiKey().isNullOrBlank()
            AiProvider.DEEPSEEK -> !secureStore.getDeepseekApiKey().isNullOrBlank()
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val r = runCatching { rootHelper.isRooted() }.getOrDefault(false)
            val t = runCatching { termuxBridge.checkAvailability().canRunCommands }.getOrDefault(false)
            withContext(Dispatchers.Main) {
                isRooted = r
                termuxReady = t
            }
        }
        runCatching {
            if (secureStore.getKeepAlive()) AgentForegroundService.start(context, "VG AI Studio Ready")
        }
        runCatching {
            if (secureStore.getOverlayEnabled()) FloatingOverlayService.start(context)
        }
    }

    LaunchedEffect(Unit) {
        TermuxEventBus.results.collect { result ->
            val output = buildString {
                if (result.stdout.isNotBlank()) append(result.stdout.trim())
                if (result.stderr.isNotBlank()) {
                    if (isNotEmpty()) append("\n")
                    append("STDERR: ${result.stderr.trim()}")
                }
                if (!result.errorMessage.isNullOrBlank()) {
                    if (isNotEmpty()) append("\n")
                    append("ERR: ${result.errorMessage}")
                }
            }
            terminalEntries = terminalEntries + TerminalEntry(
                id = UUID.randomUUID().toString(),
                command = result.command,
                output = output,
                timestampMillis = System.currentTimeMillis(),
                isError = !result.isSuccess
            )
            if (secureStore.getAutoFixLoop() && !result.isSuccess) {
                val res = aiRouter.analyzeTermuxResult(context, result, "Fix failed command: ${result.command}")
                if (res is AiCallResult.Success) {
                    latestAnalysis = res.data
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { voiceManager?.shutdown() }
    }

    VGAIStudioTheme(themeMode = themeMode) {
        val glass = LocalLiquidGlass.current
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(glass.bgTop, glass.bgMid, glass.bgBottom)
                    )
                )
        ) {
        Scaffold(
            containerColor = Color.Transparent,
        topBar = {
            Column {
                VgTopStatusBar(
                    aiReady = aiReady,
                    githubReady = !githubUsername.isNullOrBlank(),
                    termuxReady = termuxReady,
                    activeProvider = activeProvider,
                    activeModel = activeModel,
                    thinkingLevel = thinkingLevel
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppThemeMode.entries.forEach { mode ->
                        val selected = themeMode == mode
                        val dotColor = when (mode) {
                            AppThemeMode.PINK -> Color(0xFFFF5FA2)
                            AppThemeMode.BLACK -> Color(0xFF111827)
                            AppThemeMode.RED -> Color(0xFFFF2E5B)
                            AppThemeMode.WHITE -> Color(0xFFF3F4F6)
                        }
                        FilterChip(
                            selected = selected,
                            onClick = {
                                themeMode = mode
                                secureStore.saveAppTheme(mode.storageValue)
                            },
                            label = { Text(mode.displayName) },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                            }
                        )
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar {
                StudioTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        icon = { Text(tab.label.take(1)) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (activeTab) {
                StudioTab.CHAT -> ChatScreen(
                    messages = messages,
                    isBusy = isAiBusy,
                    latestAnalysis = latestAnalysis,
                    voiceStatus = voiceStatus,
                    partialTranscript = partialTranscript,
                    onSendMessage = { prompt, atts ->
                        messages = messages + ChatMessage(
                            id = UUID.randomUUID().toString(),
                            text = prompt,
                            isFromUser = true,
                            timestampMillis = System.currentTimeMillis(),
                            attachments = atts
                        )
                        isAiBusy = true
                        scope.launch {
                            val reply = when (val res = aiRouter.generate(prompt, atts)) {
                                is AiCallResult.Success -> {
                                    if (secureStore.getAutoSpeak()) voiceManager?.speak(res.data.text)
                                    res.data.text
                                }
                                is AiCallResult.Failure -> "Error: ${res.message}"
                            }
                            messages = messages + ChatMessage(
                                id = UUID.randomUUID().toString(),
                                text = reply,
                                isFromUser = false,
                                timestampMillis = System.currentTimeMillis()
                            )
                            isAiBusy = false
                        }
                    },
                    onClearChat = { messages = emptyList() },
                    onAttachTermuxLog = {
                        terminalEntries.lastOrNull()?.let { last ->
                            AttachmentItem(
                                uri = "termux://latest",
                                displayName = "termux_log.txt",
                                mimeType = "text/plain"
                            )
                        }
                    },
                    onRunSuggestedCommand = { cmd ->
                        latestAnalysis = null
                        activeTab = StudioTab.TERMINAL
                        isTermuxRunning = true
                        scope.launch {
                            termuxBridge.executeCommand(cmd)
                            isTermuxRunning = false
                        }
                    },
                    onDismissAnalysis = { latestAnalysis = null },
                    onStartListening = { voiceManager?.startListening() },
                    onStopListening = { voiceManager?.stopListening() },
                    onSpeak = { voiceManager?.speak(it) },
                    onQuickSetupTermux = {
                        activeTab = StudioTab.TERMINAL
                        isTermuxRunning = true
                        scope.launch {
                            termuxBridge.autoSetupTermux()
                            isTermuxRunning = false
                        }
                    },
                    onQuickCheckStatus = {
                        scope.launch {
                            val av = termuxBridge.checkAvailability()
                            termuxReady = av.canRunCommands
                            messages = messages + ChatMessage(
                                id = UUID.randomUUID().toString(),
                                text = "Termux: ${av.message}\nRooted: $isRooted\nGitHub: ${githubUsername ?: "Not connected"}",
                                isFromUser = false,
                                timestampMillis = System.currentTimeMillis()
                            )
                        }
                    }
                )

                StudioTab.TERMINAL -> TerminalScreen(
                    entries = terminalEntries,
                    isRooted = isRooted,
                    isRunning = isTermuxRunning,
                    onRunCommand = { cmd, root ->
                        isTermuxRunning = true
                        scope.launch {
                            termuxBridge.executeCommand(cmd, requestRootExecution = root)
                            isTermuxRunning = false
                        }
                    },
                    onAutoSetupTermux = {
                        isTermuxRunning = true
                        scope.launch {
                            termuxBridge.autoSetupTermux()
                            isTermuxRunning = false
                        }
                    },
                    onSendOutputToAi = { entry ->
                        activeTab = StudioTab.CHAT
                        val prompt = "Analyze this Termux output:\nCommand: ${entry.command}\n${entry.output}"
                        messages = messages + ChatMessage(
                            id = UUID.randomUUID().toString(),
                            text = prompt,
                            isFromUser = true,
                            timestampMillis = System.currentTimeMillis()
                        )
                    },
                    onClearLogs = { terminalEntries = emptyList() }
                )

                StudioTab.FILES -> FilesGitScreen(
                    githubUsername = githubUsername,
                    repos = repos,
                    workflowRuns = workflowRuns,
                    statusMessage = gitStatusMessage,
                    onRefreshRepos = {
                        scope.launch {
                            when (val res = githubClient.listRepos()) {
                                is GitHubResult.Success -> {
                                    repos = res.data
                                    gitStatusMessage = "Loaded ${res.data.size} repos."
                                }
                                is GitHubResult.Failure -> gitStatusMessage = res.message
                            }
                        }
                    },
                    onCreateRepo = { name, desc, priv ->
                        scope.launch {
                            when (val res = githubClient.createRepo(name, desc, priv)) {
                                is GitHubResult.Success -> {
                                    gitStatusMessage = "Created ${res.data.fullName}"
                                    repos = listOf(res.data) + repos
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
                                is GitHubResult.Success -> {
                                    workflowRuns = res.data
                                    gitStatusMessage = "Loaded ${res.data.size} runs."
                                }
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
                    installedVoices = installedVoices,
                    onVerifyGithub = { token ->
                        secureStore.saveGithubToken(token.ifBlank { null })
                        scope.launch {
                            when (val res = githubClient.verifyToken()) {
                                is GitHubResult.Success -> {
                                    githubUsername = res.data.username
                                    secureStore.saveGithubUsername(res.data.username)
                                    gitStatusMessage = "Connected as @${res.data.username}"
                                }
                                is GitHubResult.Failure -> {
                                    githubUsername = null
                                    gitStatusMessage = res.message
                                }
                            }
                        }
                    },
                    onSettingsChanged = { settingsTick++ },
                    onTestVoice = { voiceManager?.testVoice() },
                    onStopVoice = { voiceManager?.speak("") },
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
