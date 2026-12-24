package com.vg.aistudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import com.vg.aistudio.service.InstalledVoiceInfo
import com.vg.aistudio.service.VoiceGender
import com.vg.aistudio.service.VoiceLanguageOption
import java.util.Locale

@Composable
fun VoiceTtsSettingsCard(
    installedVoices: List<InstalledVoiceInfo>,
    selectedGender: VoiceGender,
    selectedVoiceName: String,
    selectedLanguage: VoiceLanguageOption,
    pitch: Float,
    speechRate: Float,
    autoSpeakEnabled: Boolean,
    onGenderChange: (VoiceGender) -> Unit,
    onVoiceSelected: (String) -> Unit,
    onLanguageSelected: (VoiceLanguageOption) -> Unit,
    onPitchChange: (Float) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onAutoSpeakChange: (Boolean) -> Unit,
    onTestVoice: () -> Unit,
    onStopVoice: () -> Unit
) {
    val palette = LocalLiquidGlass.current
    val filteredVoices = remember(installedVoices, selectedGender) {
        val exact = installedVoices.filter { it.gender == selectedGender }
        if (exact.isNotEmpty()) exact else installedVoices.filter { it.gender == VoiceGender.UNSPECIFIED }
    }

    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        strong = true,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = palette.glowPrimary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text("Voice & TTS", color = palette.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GenderSelectButton(
                label = "MALE",
                selected = selectedGender == VoiceGender.MALE,
                onClick = { onGenderChange(VoiceGender.MALE) },
                modifier = Modifier.weight(1f)
            )
            GenderSelectButton(
                label = "FEMALE",
                selected = selectedGender == VoiceGender.FEMALE,
                onClick = { onGenderChange(VoiceGender.FEMALE) },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Heuristic filter (Android TTS API has no standard gender tag; unclear voices appear as Unspecified).",
            color = palette.textSecondary,
            fontSize = 10.sp
        )
        Spacer(Modifier.height(12.dp))

        LiquidGlassDropdown(
            label = "Language",
            options = VoiceLanguageOption.entries,
            selected = selectedLanguage,
            optionLabel = { it.label },
            onSelected = onLanguageSelected
        )
        Spacer(Modifier.height(10.dp))

        val currentVoiceObj = filteredVoices.firstOrNull { it.name == selectedVoiceName }
            ?: filteredVoices.firstOrNull()
        if (currentVoiceObj != null) {
            LiquidGlassDropdown(
                label = "Installed Voice (${installedVoices.size})",
                options = filteredVoices,
                selected = currentVoiceObj,
                optionLabel = { "${it.displayName} [${it.gender.label}]" },
                onSelected = { onVoiceSelected(it.name) }
            )
        } else {
            Text(
                text = "Installed Voices: ${installedVoices.size} (None matched this filter)",
                color = palette.textSecondary,
                fontSize = 12.sp
            )
        }
        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Pitch", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = String.format(Locale.US, "%.2f", pitch),
                color = palette.glowPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = pitch,
            onValueChange = onPitchChange,
            valueRange = 0.5f..2.0f,
            colors = SliderDefaults.colors(
                thumbColor = palette.glowPrimary,
                activeTrackColor = palette.glowPrimary
            )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Speech Rate", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = String.format(Locale.US, "%.2f", speechRate),
                color = palette.glowPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Slider(
            value = speechRate,
            onValueChange = onSpeechRateChange,
            valueRange = 0.5f..2.0f,
            colors = SliderDefaults.colors(
                thumbColor = palette.glowSecondary,
                activeTrackColor = palette.glowSecondary
            )
        )
        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LiquidGlassButton(
                text = "Test Voice",
                icon = Icons.Rounded.PlayArrow,
                onClick = onTestVoice,
                modifier = Modifier.weight(1f)
            )
            LiquidGlassButton(
                text = "Stop Voice",
                icon = Icons.Rounded.Stop,
                isPrimary = false,
                onClick = onStopVoice,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(12.dp))

        LiquidGlassSwitch(
            title = "Auto-Speak Replies",
            subtitle = "Read AI responses aloud automatically when ON",
            checked = autoSpeakEnabled,
            onCheckedChange = onAutoSpeakChange,
            icon = Icons.Rounded.RecordVoiceOver
        )
    }
}

@Composable
private fun GenderSelectButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLiquidGlass.current
    val shape = RoundedCornerShape(16.dp)
    val bgBrush = if (selected) {
        Brush.horizontalGradient(listOf(palette.glowPrimary, palette.glowSecondary))
    } else {
        Brush.horizontalGradient(listOf(palette.glassSurfaceStrong, palette.glassSurface))
    }
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(shape)
            .background(bgBrush, shape)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) palette.glassBorder else palette.glassBorder.copy(alpha = 0.5f),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else palette.textPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
        if (selected) {
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}
