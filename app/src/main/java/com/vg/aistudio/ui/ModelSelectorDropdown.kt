package com.vg.aistudio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.vg.aistudio.ai.*

@Composable
fun HeaderModelSelector(
    autoModeEnabled: Boolean,
    activeProvider: AiProviderType,
    activeModelId: String,
    providerStatuses: Map<AiProviderType, ProviderHealthStatus>,
    onSelectModel: (AiProviderType, String) -> Unit,
    onRetryProvider: (AiProviderType) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLiquidGlass.current
    var showDialog by remember { mutableStateOf(false) }

    val chipText = if (autoModeEnabled) {
        "AUTO • ${activeProvider.displayName}"
    } else {
        "${activeProvider.displayName} • ${activeModelId.ifBlank { "Select Model" }}"
    }

    Row(
        modifier = modifier
            .liquidGlassSurface(palette, cornerRadius = 16.dp, strong = true, elevation = 2.dp)
            .clickable { showDialog = true }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (autoModeEnabled) Icons.Rounded.AutoAwesome else Icons.Rounded.Memory,
            contentDescription = "Model Selector",
            tint = palette.glowPrimary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = chipText,
            color = palette.textPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, tint = palette.textPrimary, modifier = Modifier.size(18.dp))
    }

    if (showDialog) {
        LiquidGlassDialog(
            title = "Select AI Provider & Model",
            onDismiss = { showDialog = false }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AiProviderType.entries.forEach { provider ->
                    val status = providerStatuses[provider] ?: ProviderHealthStatus(provider)
                    val connState = when (status.validationState) {
                        ProviderValidationState.VALID -> ConnectionState.CONNECTED
                        ProviderValidationState.CHECKING -> ConnectionState.CHECKING
                        else -> ConnectionState.DISCONNECTED
                    }

                    LiquidGlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 16.dp,
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = provider.displayName,
                                color = palette.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LiquidGlassStatusChip(
                                    label = status.validationState.name,
                                    state = connState
                                )
                                Spacer(Modifier.width(4.dp))
                                IconButton(
                                    onClick = { onRetryProvider(provider) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Refresh,
                                        contentDescription = "Retry ${provider.displayName}",
                                        tint = palette.glowPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        if (!status.lastError.isNullOrBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = status.lastError,
                                color = palette.statusRed,
                                fontSize = 11.sp
                            )
                        }

                        if (status.availableModels.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            status.availableModels.forEach { model ->
                                val isSelected = activeProvider == provider && activeModelId == model.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onSelectModel(provider, model.id)
                                            showDialog = false
                                        }
                                        .padding(vertical = 6.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                        contentDescription = null,
                                        tint = if (isSelected) palette.glowPrimary else palette.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = model.displayName,
                                        color = palette.textPrimary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
