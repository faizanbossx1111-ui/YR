package com.vg.aistudio.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vg.aistudio.bridge.GitHubRepository
import com.vg.aistudio.bridge.GitHubWorkflowRun

@Composable
fun FilesGitScreen(
    githubUsername: String?,
    repos: List<GitHubRepository>,
    workflowRuns: List<GitHubWorkflowRun>,
    statusMessage: String,
    onRefreshRepos: () -> Unit,
    onCreateRepo: (name: String, description: String, isPrivate: Boolean) -> Unit,
    onEnablePages: (owner: String, repo: String, branch: String) -> Unit,
    onTriggerWorkflow: (owner: String, repo: String, workflowFile: String, branch: String) -> Unit,
    onLoadRuns: (owner: String, repo: String) -> Unit,
    onPushFile: (owner: String, repo: String, branch: String, path: String, content: String, message: String) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var newRepoName by remember { mutableStateOf("") }
    var newRepoDesc by remember { mutableStateOf("") }
    var newRepoPrivate by remember { mutableStateOf(false) }

    var pushOwner by remember { mutableStateOf(githubUsername.orEmpty()) }
    var pushRepo by remember { mutableStateOf("") }
    var pushBranch by remember { mutableStateOf("main") }
    var pushPath by remember { mutableStateOf("README.md") }
    var pushMessage by remember { mutableStateOf("Update from VG AI Studio") }
    var pushContent by remember { mutableStateOf("") }

    LaunchedEffect(githubUsername) {
        if (pushOwner.isBlank() && !githubUsername.isNullOrBlank()) {
            pushOwner = githubUsername
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            VgCard {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("GitHub Control", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (!githubUsername.isNullOrBlank()) "Connected as @$githubUsername" else "Not connected (set PAT in Settings)",
                        fontSize = 13.sp
                    )
                    if (statusMessage.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(statusMessage, fontSize = 12.sp, color = MaterialTheme.colorScheme.tertiary)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VgGlowButton(text = "Refresh Repos", onClick = onRefreshRepos)
                        OutlinedButton(onClick = { showCreateDialog = true }) { Text("New Repo") }
                    }
                }
            }
        }

        item {
            VgCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Quick File Push", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    OutlinedTextField(value = pushOwner, onValueChange = { pushOwner = it }, label = { Text("Owner") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pushRepo, onValueChange = { pushRepo = it }, label = { Text("Repo Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = pushBranch, onValueChange = { pushBranch = it }, label = { Text("Branch") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = pushPath, onValueChange = { pushPath = it }, label = { Text("File Path") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(value = pushMessage, onValueChange = { pushMessage = it }, label = { Text("Commit Message") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = pushContent, onValueChange = { pushContent = it }, label = { Text("File Content") }, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth())
                    VgGlowButton(
                        text = "Push File to GitHub",
                        enabled = pushOwner.isNotBlank() && pushRepo.isNotBlank() && pushPath.isNotBlank(),
                        onClick = { onPushFile(pushOwner.trim(), pushRepo.trim(), pushBranch.trim(), pushPath.trim(), pushContent, pushMessage.trim()) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        items(repos, key = { it.fullName }) { repo ->
            val owner = repo.ownerLogin ?: githubUsername.orEmpty()
            val branch = repo.defaultBranch ?: "main"
            VgCard {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(repo.fullName, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    if (!repo.description.isNullOrBlank()) {
                        Text(repo.description, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        VgActionChip("Use") {
                            pushOwner = owner
                            pushRepo = repo.name
                            pushBranch = branch
                        }
                        VgActionChip("Pages") { onEnablePages(owner, repo.name, branch) }
                        VgActionChip("Build") { onTriggerWorkflow(owner, repo.name, "build.yml", branch) }
                        VgActionChip("Runs") { onLoadRuns(owner, repo.name) }
                    }
                }
            }
        }

        if (workflowRuns.isNotEmpty()) {
            item {
                Text("Recent Workflow Runs", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            items(workflowRuns, key = { it.id }) { run ->
                VgCard {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("${run.name ?: "Workflow"} · ${run.status ?: "?"} / ${run.conclusion ?: "pending"}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Branch: ${run.headBranch ?: "-"} · ${run.createdAt ?: ""}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create GitHub Repo") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = newRepoName, onValueChange = { newRepoName = it }, label = { Text("Repo Name") }, singleLine = true)
                    OutlinedTextField(value = newRepoDesc, onValueChange = { newRepoDesc = it }, label = { Text("Description") })
                    Row {
                        Checkbox(checked = newRepoPrivate, onCheckedChange = { newRepoPrivate = it })
                        Text("Private repository")
                    }
                }
            },
            confirmButton = {
                VgGlowButton(text = "Create", enabled = newRepoName.isNotBlank(), onClick = {
                    onCreateRepo(newRepoName.trim(), newRepoDesc.trim(), newRepoPrivate)
                    newRepoName = ""
                    newRepoDesc = ""
                    showCreateDialog = false
                })
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }
}
