package com.vg.aistudio.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

@Composable
fun LiquidGlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val palette = LocalLiquidGlass.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(palette.bgTop, palette.bgMid, palette.bgBottom)))
    ) {
        Box(
            modifier = Modifier
                .size(260.dp)
                .offset(x = (-60).dp, y = (-40).dp)
                .safeGlassBlur(40.dp)
                .clip(CircleShape)
                .background(palette.orbOne)
        )
        Box(
            modifier = Modifier
                .size(240.dp)
                .align(Alignment.BottomEnd)
                .offset(x = 60.dp, y = 40.dp)
                .safeGlassBlur(40.dp)
                .clip(CircleShape)
                .background(palette.orbTwo)
        )
        content()
    }
}

@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    strong: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalLiquidGlass.current
    Column(
        modifier = modifier
            .liquidGlassSurface(palette, cornerRadius, strong)
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun LiquidGlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    isPrimary: Boolean = true
) {
    val palette = LocalLiquidGlass.current
    val shape = RoundedCornerShape(16.dp)
    val bgBrush = if (isPrimary) {
        Brush.horizontalGradient(listOf(palette.glowPrimary, palette.glowSecondary))
    } else {
        Brush.horizontalGradient(listOf(palette.glassSurfaceStrong, palette.glassSurface))
    }
    val fgColor = if (isPrimary) Color.White else palette.textPrimary

    Row(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(bgBrush, shape)
            .border(1.dp, palette.glassBorder.copy(alpha = 0.7f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fgColor.copy(alpha = if (enabled) 1f else 0.5f),
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            color = fgColor.copy(alpha = if (enabled) 1f else 0.5f),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun LiquidGlassInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    leadingIcon: ImageVector? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    val palette = LocalLiquidGlass.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.liquidGlassSurface(palette, cornerRadius = 16.dp, strong = true, elevation = 2.dp),
        placeholder = { Text(placeholder, color = palette.textSecondary, fontSize = 13.sp) },
        singleLine = singleLine,
        leadingIcon = leadingIcon?.let {
            { Icon(it, contentDescription = null, tint = palette.glowPrimary, modifier = Modifier.size(18.dp)) }
        },
        trailingIcon = trailing,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = palette.textPrimary,
            unfocusedTextColor = palette.textPrimary,
            focusedBorderColor = Color.Transparent,
            unfocusedBorderColor = Color.Transparent,
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            cursorColor = palette.glowPrimary
        )
    )
}

@Composable
fun <T> LiquidGlassDropdown(
    label: String,
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLiquidGlass.current
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlassSurface(palette, cornerRadius = 16.dp, strong = true, elevation = 2.dp)
                .clickable { expanded = true }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "$label: ${optionLabel(selected)}",
                color = palette.textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, tint = palette.textPrimary)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { item ->
                DropdownMenuItem(
                    text = { Text(optionLabel(item)) },
                    onClick = {
                        onSelected(item)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
fun LiquidGlassSwitch(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val palette = LocalLiquidGlass.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlassSurface(palette, cornerRadius = 16.dp, strong = false, elevation = 2.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = palette.glowPrimary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, color = palette.textSecondary, fontSize = 11.sp)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = palette.glowPrimary
            )
        )
    }
}

@Composable
fun LiquidGlassStatusChip(
    label: String,
    state: ConnectionState,
    modifier: Modifier = Modifier
) {
    val palette = LocalLiquidGlass.current
    val dotColor by animateColorAsState(
        targetValue = when (state) {
            ConnectionState.CONNECTED -> palette.statusGreen
            ConnectionState.DISCONNECTED -> palette.statusRed
            ConnectionState.CHECKING -> palette.statusYellow
        },
        animationSpec = tween(250),
        label = "statusDot"
    )
    Row(
        modifier = modifier
            .liquidGlassSurface(palette, cornerRadius = 50.dp, strong = true, elevation = 1.dp)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(Modifier.width(4.dp))
        Text(label, color = palette.textPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun LiquidGlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    tint: Color? = null
) {
    val palette = LocalLiquidGlass.current
    Box(
        modifier = modifier
            .size(size)
            .liquidGlassSurface(palette, cornerRadius = size / 2, strong = true, elevation = 3.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint ?: palette.textPrimary,
            modifier = Modifier.size(size * 0.52f)
        )
    }
}

@Composable
fun LiquidGlassDialog(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalLiquidGlass.current
    Dialog(onDismissRequest = onDismiss) {
        LiquidGlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            strong = true,
            contentPadding = PaddingValues(18.dp)
        ) {
            Text(title, color = palette.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiquidGlassBottomSheet(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalLiquidGlass.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.glassSurfaceStrong,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        content = content
    )
}

@Composable
fun VgLiquidGlassHeader(
    aiState: ConnectionState,
    githubState: ConnectionState,
    termuxState: ConnectionState,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLiquidGlass.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(palette.glowPrimary, palette.glowSecondary))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.SmartToy, contentDescription = "VG Logo", tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "VG AI Studio",
                color = palette.textPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            LiquidGlassStatusChip("AI", aiState)
            LiquidGlassStatusChip("GH", githubState)
            LiquidGlassStatusChip("TX", termuxState)
        }
        Spacer(Modifier.width(6.dp))
        LiquidGlassIconButton(
            icon = Icons.Rounded.Settings,
            contentDescription = "Settings",
            onClick = onSettingsClick,
            size = 34.dp
        )
    }
}

data class VgNavItem(val id: String, val label: String, val icon: ImageVector)

@Composable
fun LiquidGlassNavigation(
    items: List<VgNavItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLiquidGlass.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .liquidGlassSurface(palette, cornerRadius = 26.dp, strong = true, elevation = 10.dp)
            .padding(6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEach { item ->
            val selected = item.id == selectedId
            val shape = RoundedCornerShape(18.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(shape)
                    .then(
                        if (selected) {
                            Modifier
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            palette.glowPrimary.copy(alpha = 0.25f),
                                            palette.glowSecondary.copy(alpha = 0.25f)
                                        )
                                    ),
                                    shape
                                )
                                .border(1.dp, palette.glowPrimary.copy(alpha = 0.7f), shape)
                        } else Modifier
                    )
                    .clickable { onSelect(item.id) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = if (selected) palette.glowPrimary else palette.textSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.label,
                    color = if (selected) palette.textPrimary else palette.textSecondary,
                    fontSize = 10.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
