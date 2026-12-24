package com.vg.aistudio.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vg.aistudio.data.TerminalEntry

@Composable
fun TerminalScreen(
    entries: List<TerminalEntry>,
    isRooted: Boolean,
    isRunning: Boolean,
    onRunCommand: (command: String, useRoot: Boolean) -> Unit,
    onAutoSetupTermux: () -> Unit,
    onSendOutputToAi: (TerminalEntry) -> Unit,
    onClearLogs: () -> Unit
) {
    var commandInput by remember { mutableStateOf("") }
    var useRoot by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            VgGlowButton(
                text = "Auto-Setup Termux",
                onClick = onAutoSetupTermux,
                enabled = !isRunning,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(onClick = onClearLogs) {
                Text("Clear Logs", fontSize = 12.sp)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(entries, key = { it.id }) { entry ->
                VgCard(
                    borderColor = if (entry.isError) Color(0xFFFF5252) else MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "$ ${entry.command}",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = entry.output.ifBlank { "(no output)" },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = if (entry.isError) Color(0xFFFF8A80) else MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        TextButton(
                            onClick = { onSendOutputToAi(entry) },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) {
                            Text("Send Output to AI", fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (isRooted) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = useRoot, onCheckedChange = { useRoot = it })
                Text("Run as Root (su)", fontSize = 12.sp)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = commandInput,
                onValueChange = { commandInput = it },
                placeholder = { Text("Enter Termux command...", fontSize = 13.sp) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = RoundedCornerShape(10.dp)
            )
            VgGlowButton(
                text = "Run",
                enabled = !isRunning && commandInput.isNotBlank(),
                onClick = {
                    val cmd = commandInput.trim()
                    commandInput = ""
                    onRunCommand(cmd, useRoot && isRooted)
                }
            )
        }
    }
}
