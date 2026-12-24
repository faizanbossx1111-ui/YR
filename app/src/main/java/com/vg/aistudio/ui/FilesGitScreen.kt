package com.vg.aistudio.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vg.aistudio.bridge.GitHubRepository

@Composable
fun FilesGitScreen(
    githubUsername: String?,
    repos: List<GitHubRepository>,
    workflowRuns: List<Any>,
    statusMessage: String,
    onRefreshRepos: () -> Unit,
    onCreateRepo: (String, String, Boolean) -> Unit,
    onEnablePages: (String, String, String) -> Unit,
    onTriggerWorkflow: (String, String, String, String) -> Unit,
    onLoadRuns: (String, String) -> Unit,
    onPushFile: (String, String, String, String, String, String) -> Unit
) {
    val palette = LocalLiquidGlass.current
    var showCreateDialog by remember { mutableStateOf(false) }
    var showPushDialog by remember { mutableStateOf(false) }

    var newRepoName by remember { mutableStateOf("") }
    var newRepoDesc by remember { mutableStateOf("") }
    var newRepoPrivate by remember { mutableStateOf(false) }

    var pushOwner by remember { mutableStateOf(githubUsername.orEmpty()) }
    var pushRepo by remember { mutableStateOf("") }
    var pushBranch by remember { mutableStateOf("main") }
    var pushPath by remember { mutableStateOf("README.md") }
    var pushContent by remember { mutableStateOf("") }
    var pushMsg by remember { mutableStateOf("Update via VG AI Studio") }

    LaunchedEffect(githubUsername) {
        if (pushOwner.isBlank() && !githubUsername.isNullOrBlank()) {
            pushOwner = githubUsername
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 20.dp,
                strong = true,
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Files & Git",
                            color = palette.textPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = githubUsername?.let { "Connected as @$it" } ?: "Not connected",
                            color = if (githubUsername != null) palette.statusGreen else palette.statusRed,
                            fontSize = 11.sp
                        )
                    }
                    LiquidGlassStatusChip(
                        label = if (githubUsername != null) "ONLINE" else "OFFLINE",
                        state = if (githubUsername != null) ConnectionState.CONNECTED else ConnectionState.DISCONNECTED
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = statusMessage,
                    color = palette.textSecondary,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    LiquidGlassButton(
                        text = "Refresh",
                        icon = Icons.Rounded.Refresh,
                        onClick = onRefreshRepos,
                        modifier = Modifier.weight(1f)
                    )
                    LiquidGlassButton(
                        text = "New Repo",
                        icon = Icons.Rounded.Add,
                        isPrimary = false,
                        onClick = { showCreateDialog = true },
                        modifier = Modifier.weight(1f)
                    )
                    LiquidGlassButton(
                        text = "Push File",
                        icon = Icons.Rounded.UploadFile,
                        isPrimary = false,
                        onClick = { showPushDialog = true },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (repos.isEmpty()) {
            item {
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Text(
                        text = "No repositories loaded yet. Tap Refresh to load your GitHub repositories.",
                        color = palette.textSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            items(repos, key = { it.fullName }) { repo ->
                val parts = repo.fullName.split("/")
                val owner = parts.getOrNull(0).orEmpty()
                val name = parts.getOrNull(1).orEmpty()
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Text(
                        text = repo.fullName,
                        color = palette.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!repo.description.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = repo.description,
                            color = palette.textSecondary,
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LiquidGlassButton(
                            text = "Build APK",
                            icon = Icons.Rounded.PlayArrow,
                            onClick = { onTriggerWorkflow(owner, name, "build.yml", "main") },
                            modifier = Modifier.weight(1f)
                        )
                        LiquidGlassButton(
                            text = "Runs",
                            icon = Icons.Rounded.History,
                            isPrimary = false,
                            onClick = { onLoadRuns(owner, name) },
                            modifier = Modifier.weight(0.8f)
                        )
                        LiquidGlassButton(
                            text = "Pages",
                            icon = Icons.Rounded.Public,
                            isPrimary = false,
                            onClick = { onEnablePages(owner, name, "main") },
                            modifier = Modifier.weight(0.8f)
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        LiquidGlassDialog(
            title = "Create GitHub Repository",
            onDismiss = { showCreateDialog = false }
        ) {
            LiquidGlassInput(
                value = newRepoName,
                onValueChange = { newRepoName = it },
                placeholder = "Repository name"
            )
            Spacer(Modifier.height(8.dp))
            LiquidGlassInput(
                value = newRepoDesc,
                onValueChange = { newRepoDesc = it },
                placeholder = "Description (optional)"
            )
            Spacer(Modifier.height(8.dp))
            LiquidGlassSwitch(
                title = "Private Repository",
                checked = newRepoPrivate,
                onCheckedChange = { newRepoPrivate = it }
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidGlassButton(
                    text = "Cancel",
                    isPrimary = false,
                    onClick = { showCreateDialog = false },
                    modifier = Modifier.weight(1f)
                )
                LiquidGlassButton(
                    text = "Create",
                    onClick = {
                        if (newRepoName.isNotBlank()) {
                            onCreateRepo(newRepoName.trim(), newRepoDesc.trim(), newRepoPrivate)
                            newRepoName = ""
                            newRepoDesc = ""
                            showCreateDialog = false
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    if (showPushDialog) {
        LiquidGlassDialog(
            title = "Push File to GitHub",
            onDismiss = { showPushDialog = false }
        ) {
            LiquidGlassInput(value = pushOwner, onValueChange = { pushOwner = it }, placeholder = "Owner")
            Spacer(Modifier.height(6.dp))
            LiquidGlassInput(value = pushRepo, onValueChange = { pushRepo = it }, placeholder = "Repo name")
            Spacer(Modifier.height(6.dp))
            LiquidGlassInput(value = pushBranch, onValueChange = { pushBranch = it }, placeholder = "Branch (main)")
            Spacer(Modifier.height(6.dp))
            LiquidGlassInput(value = pushPath, onValueChange = { pushPath = it }, placeholder = "File path (e.g. README.md)")
            Spacer(Modifier.height(6.dp))
            LiquidGlassInput(value = pushMsg, onValueChange = { pushMsg = it }, placeholder = "Commit message")
            Spacer(Modifier.height(6.dp))
            LiquidGlassInput(value = pushContent, onValueChange = { pushContent = it }, placeholder = "File content", singleLine = false)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LiquidGlassButton(
                    text = "Cancel",
                    isPrimary = false,
                    onClick = { showPushDialog = false },
                    modifier = Modifier.weight(1f)
                )
                LiquidGlassButton(
                    text = "Push",
                    onClick = {
                        if (pushOwner.isNotBlank() && pushRepo.isNotBlank() && pushPath.isNotBlank()) {
                            onPushFile(pushOwner.trim(), pushRepo.trim(), pushBranch.trim(), pushPath.trim(), pushContent, pushMsg.trim())
                            showPushDialog = false
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
