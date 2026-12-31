package com.r47u.bit2board.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.r47u.bit2board.common.tactile.KeycapProfile
import com.r47u.bit2board.common.tactile.LightingMode
import com.r47u.bit2board.common.tactile.SoundProfile
import com.r47u.bit2board.common.tactile.TactileConfig
import com.r47u.bit2board.common.tactile.TactileKeyRole
import com.r47u.bit2board.common.tactile.TactilePalette
import com.r47u.bit2board.feature.ime.tactile.TactileSoundPlayer
import com.r47u.bit2board.theme.KeyboardColorScheme
import com.r47u.bit2board.theme.TactilePressBus
import com.r47u.bit2board.theme.keycapMaterial
import com.r47u.bit2board.theme.rememberTactileClockMs
import com.r47u.bit2board.theme.tactileKeycap
import com.r47u.bit2board.theme.tactileLightingColor

private val SheetBg = Color(0xFF1C1E24)
private val ChipBg = Color(0xFF2A2D36)
private val ChipSelectedBorder = Color(0xFF4C8DFF)
private val ApplyBlue = Color(0xFF3B82F6)

private enum class TactileTab(val label: String) {
    KEYCAPS("Keycaps"), LIGHTING("Lighting"), SOUND("Sound")
}

/**
 * "Bit2Board Tactile Light" custom-theme editor: live keyboard preview on
 * top, Keycaps / Lighting / Sound tabs, big Apply button. Tapping preview
 * keys plays the selected switch sound (space/backspace/enter distinct)
 * and drives Reactive/Ripple lighting.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TactileThemeEditorScreen(
    initial: TactileConfig,
    onApply: (TactileConfig) -> Unit,
    onBack: () -> Unit
) {
    var config by remember {
        mutableStateOf(
            if (initial.enabled) initial.copy(enabled = true)
            else TactileConfig.EDITOR_DEFAULT
        )
    }
    var tab by remember { mutableStateOf(TactileTab.KEYCAPS) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SheetBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = TactileConfig.THEME_NAME,
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { config = TactileConfig.EDITOR_DEFAULT }) {
                Text("Reset", color = ApplyBlue, fontSize = 14.sp)
            }
        }

        TactilePreviewKeyboard(config = config)

        Spacer(Modifier.height(14.dp))

        // Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ChipBg)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TactileTab.entries.forEach { t ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (tab == t) Color(0xFF3A3E4A) else Color.Transparent)
                        .clickable { tab = t }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = t.label,
                        color = if (tab == t) Color.White else Color(0xFF9AA0AE),
                        fontSize = 14.sp,
                        fontWeight = if (tab == t) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        when (tab) {
            TactileTab.KEYCAPS -> {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    KeycapProfile.entries.forEach { profile ->
                        TactileChip(
                            label = profile.displayName,
                            selected = config.keycap == profile
                        ) { config = config.copy(keycap = profile) }
                    }
                }
            }

            TactileTab.LIGHTING -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LightingMode.entries.forEach { mode ->
                        TactileChip(
                            label = mode.displayName,
                            selected = config.lighting == mode
                        ) { config = config.copy(lighting = mode) }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Rainbow swatch
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.sweepGradient(
                                    listOf(
                                        Color.Red, Color.Yellow, Color.Green,
                                        Color.Cyan, Color.Blue, Color.Magenta, Color.Red
                                    )
                                )
                            )
                            .border(
                                width = if (config.rainbow) 2.5.dp else 0.dp,
                                color = if (config.rainbow) Color.White else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { config = config.copy(rainbow = true) }
                    )
                    TactilePalette.solids.forEach { argb ->
                        val selected = !config.rainbow && config.lightingColorArgb == argb
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (selected) 2.5.dp else 0.dp,
                                    color = if (selected) Color.White else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable {
                                    config = config.copy(
                                        rainbow = false,
                                        lightingColorArgb = argb
                                    )
                                }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                TactileSliderRow(
                    label = "Brightness",
                    valueText = "${(config.brightness * 100).toInt()}%",
                    value = config.brightness,
                    range = 0f..1f
                ) { config = config.copy(brightness = it) }
                TactileSliderRow(
                    label = "Speed",
                    valueText = String.format("%.1fx", config.speed),
                    value = config.speed,
                    range = 0.25f..3f
                ) { config = config.copy(speed = it) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Shine-Through Legends",
                        color = Color(0xFFC9CDD6),
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = config.shineThroughLegends,
                        onCheckedChange = { config = config.copy(shineThroughLegends = it) }
                    )
                }
            }

            TactileTab.SOUND -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SoundProfile.entries.forEach { profile ->
                        TactileChip(
                            label = profile.displayName,
                            selected = config.sound == profile
                        ) {
                            config = config.copy(sound = profile)
                            TactileSoundPlayer.play(
                                profile, TactileKeyRole.LETTER, config.volumePercent
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                TactileSliderRow(
                    label = "Volume",
                    valueText = "${config.volumePercent}%",
                    value = config.volumePercent.toFloat(),
                    range = 0f..100f
                ) { config = config.copy(volumePercent = it.toInt()) }
                Text(
                    "Tap the preview keys — space, backspace and enter each have their own sound.",
                    color = Color(0xFF8A90A0),
                    fontSize = 12.sp
                )
            }
        }

        Spacer(Modifier.height(22.dp))

        Button(
            onClick = { onApply(config.copy(enabled = true).sanitized()) },
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(27.dp),
            colors = ButtonDefaults.buttonColors(containerColor = ApplyBlue)
        ) {
            Text("Apply Theme", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("Cancel", color = Color(0xFF9AA0AE))
        }
    }
}

@Composable
private fun TactileChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color(0xFF24304A) else ChipBg)
            .border(
                width = if (selected) 1.5.dp else 0.dp,
                color = if (selected) ChipSelectedBorder else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Text(
            text = label,
            color = if (selected) Color(0xFFBFD6FF) else Color(0xFFC9CDD6),
            fontSize = 13.5.sp
        )
    }
}

@Composable
private fun TactileSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(label, color = Color(0xFFC9CDD6), fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(valueText, color = Color(0xFF8A90A0), fontSize = 13.sp)
    }
    Slider(
        value = value,
        onValueChange = onChange,
        valueRange = range,
        colors = SliderDefaults.colors(
            thumbColor = Color.White,
            activeTrackColor = ApplyBlue,
            inactiveTrackColor = Color(0xFF3A3E4A)
        )
    )
}

private data class PreviewKey(
    val label: String,
    val weight: Float = 1f,
    val role: TactileKeyRole = TactileKeyRole.LETTER,
    val modifier: Boolean = false,
    val enter: Boolean = false
)

@Composable
private fun TactilePreviewKeyboard(config: TactileConfig) {
    val scheme = KeyboardColorScheme.TactileLight
    val material = keycapMaterial(config.keycap)
    val clockMs = rememberTactileClockMs(
        running = config.enabled && config.lighting.animated
    )
    val rows: List<List<PreviewKey>> = remember {
        listOf(
            "qwertyuiop".map { PreviewKey(it.toString()) },
            "asdfghjkl".map { PreviewKey(it.toString()) },
            listOf(PreviewKey("⇧", 1.5f, TactileKeyRole.SHIFT, modifier = true)) +
                "zxcvbnm".map { PreviewKey(it.toString()) } +
                PreviewKey("⌫", 1.5f, TactileKeyRole.BACKSPACE, modifier = true),
            listOf(
                PreviewKey("?123", 1.4f, TactileKeyRole.MODIFIER, modifier = true),
                PreviewKey(",", 0.8f, TactileKeyRole.MODIFIER, modifier = true),
                PreviewKey("English", 4.2f, TactileKeyRole.SPACE),
                PreviewKey(".", 0.8f, TactileKeyRole.MODIFIER, modifier = true),
                PreviewKey("⏎", 1.4f, TactileKeyRole.ENTER, enter = true)
            )
        )
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(scheme.containerBackground)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // Toolbar row
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("◐", "▦", "☰", "▤", "⚙", "🎙").forEach {
                Text(it, color = Color(0xFF5A5A5E), fontSize = 13.sp)
            }
        }
        rows.forEachIndexed { rowIndex, row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                val totalWeight = row.sumOf { it.weight.toDouble() }.toFloat()
                var acc = 0f
                row.forEachIndexed { keyIndex, key ->
                    val xFrac = (acc + key.weight / 2f) / totalWeight
                    acc += key.weight
                    val yFrac = rowIndex / 3f
                    val face = when {
                        key.enter -> scheme.accentColor
                        key.modifier -> scheme.actionKeyBackground
                        else -> scheme.keyBackground
                    }
                    val lighting = tactileLightingColor(
                        config = config,
                        xFrac = xFrac,
                        yFrac = yFrac,
                        keySeed = rowIndex * 16 + keyIndex,
                        nowMs = clockMs,
                        presses = TactilePressBus.presses
                    )
                    val legendBase = when {
                        key.enter -> Color.White
                        key.modifier -> scheme.actionKeyForeground
                        else -> scheme.keyForeground
                    }
                    val legend = if (config.shineThroughLegends && lighting != null) {
                        lerp(legendBase, lighting.copy(alpha = 1f), 0.55f)
                    } else legendBase
                    Box(
                        modifier = Modifier
                            .weight(key.weight)
                            .height(46.dp)
                            .clip(RoundedCornerShape(material.cornerDp.dp))
                            .background(face.copy(alpha = material.faceAlpha))
                            .tactileKeycap(
                                config = config,
                                faceColor = face,
                                lighting = lighting,
                                pressed = false
                            )
                            .clickable {
                                TactilePressBus.record(xFrac, yFrac)
                                TactileSoundPlayer.play(
                                    config.sound, key.role, config.volumePercent
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = key.label,
                            color = legend,
                            fontSize = if (key.label.length > 2) 12.sp else 16.sp
                        )
                    }
                }
            }
        }
    }
}
