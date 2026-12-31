package com.r47u.bit2board.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.r47u.bit2board.common.tactile.KeycapProfile
import com.r47u.bit2board.common.tactile.LightingMode
import com.r47u.bit2board.common.tactile.TactileConfig
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Rendering support for the tactile theme: keycap materials, per-key
 * lighting and the press bus that feeds Reactive/Ripple effects.
 * All drawing is allocation-light Canvas work in drawBehind; the
 * animation clock only runs while a tactile animated mode is composed
 * (IME hidden => composition disposed => clock stops).
 */

/** Material approximation per keycap profile. */
data class KeycapMaterial(
    val cornerDp: Float,
    /** Bottom bevel / side-wall depth that gives the cap its thickness. */
    val bevelDp: Float,
    /** Top gloss highlight strength 0..1. */
    val gloss: Float,
    /** Key face opacity (translucent profiles < 1). */
    val faceAlpha: Float,
    /** Colored glow bleeding from under the cap (Pudding/Stealth), or null. */
    val baseGlow: Color?,
    val shadowTint: Color?,
    /** Frosted/Crystal milky overlay strength. */
    val milkiness: Float = 0f
)

fun keycapMaterial(profile: KeycapProfile): KeycapMaterial = when (profile) {
    KeycapProfile.CHICLET -> KeycapMaterial(10f, 3.5f, 0.12f, 1f, null, null)
    KeycapProfile.OEM -> KeycapMaterial(6f, 5f, 0.06f, 1f, null, null)
    KeycapProfile.SA_RETRO -> KeycapMaterial(12f, 7f, 0.18f, 1f, null, null)
    KeycapProfile.DSA -> KeycapMaterial(8f, 2.5f, 0.08f, 1f, null, null)
    KeycapProfile.FROSTED -> KeycapMaterial(10f, 2f, 0.25f, 0.74f, null, null, milkiness = 0.45f)
    KeycapProfile.CRYSTAL -> KeycapMaterial(12f, 2f, 0.42f, 0.56f, Color(0xFFBFE3FF), null, milkiness = 0.30f)
    KeycapProfile.CERAMIC -> KeycapMaterial(11f, 4f, 0.55f, 1f, null, Color(0xFF8FA3BF))
    KeycapProfile.PUDDING -> KeycapMaterial(10f, 3f, 0.20f, 0.96f, Color(0xFFFFF6E8), null)
    KeycapProfile.STEALTH -> KeycapMaterial(9f, 3.5f, 0.10f, 1f, Color(0xFFFFC9A3), null)
}

/** Recent key presses in board-fraction coordinates, for Reactive/Ripple. */
object TactilePressBus {
    data class Press(val xFrac: Float, val yFrac: Float, val atMs: Long)

    var presses by mutableStateOf<List<Press>>(emptyList())
        private set

    fun record(xFrac: Float, yFrac: Float, nowMs: Long = System.currentTimeMillis()) {
        presses = (presses.filter { nowMs - it.atMs < 1000 } +
            Press(xFrac.coerceIn(0f, 1f), yFrac.coerceIn(0f, 1f), nowMs)).takeLast(6)
    }
}

/** Frame clock (ms) that only ticks while [running] and composed. */
@Composable
fun rememberTactileClockMs(running: Boolean): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        while (true) {
            withFrameMillis { now = System.currentTimeMillis() }
        }
    }
    return now
}

private fun hueColor(hueDeg: Float, alpha: Float): Color =
    Color.hsv(((hueDeg % 360f) + 360f) % 360f, 0.72f, 1f, alpha.coerceIn(0f, 1f))

/**
 * Lighting overlay color for one key, or null when dark.
 * [xFrac]/[yFrac] are the key center in board fractions (0..1).
 */
fun tactileLightingColor(
    config: TactileConfig,
    xFrac: Float,
    yFrac: Float,
    keySeed: Int,
    nowMs: Long,
    presses: List<TactilePressBus.Press>
): Color? {
    if (!config.enabled || config.lighting == LightingMode.OFF) return null
    val b = config.brightness
    if (b <= 0.01f) return null
    val t = nowMs / 1000.0 * config.speed
    fun base(hueShift: Float, alpha: Float): Color =
        if (config.rainbow) hueColor(xFrac * 300f + hueShift, alpha)
        else Color(config.lightingColorArgb).copy(alpha = alpha.coerceIn(0f, 1f))

    return when (config.lighting) {
        LightingMode.OFF -> null
        LightingMode.STATIC -> base(0f, 0.34f * b)
        LightingMode.BREATHING -> {
            val pulse = 0.5 + 0.5 * sin(t * 2 * PI / 3.2)
            base((t * 18).toFloat(), (0.10f + 0.34f * pulse.toFloat()) * b)
        }
        LightingMode.WAVE -> {
            val sweep = 0.5 + 0.5 * sin((xFrac * 2.2 - t * 0.55) * 2 * PI)
            base((t * 70).toFloat(), (0.16f + 0.34f * sweep.toFloat()) * b)
        }
        LightingMode.WATERFALL -> {
            val flow = 0.5 + 0.5 * sin((yFrac * 2.6 - t * 0.9 + xFrac * 0.35) * 2 * PI)
            base(xFrac * 60f, (0.14f + 0.36f * flow.toFloat()) * b)
        }
        LightingMode.STARLIGHT -> {
            val phase = ((keySeed * 2654435761L) ushr 8) % 628 / 100.0
            val twinkle = 0.5 + 0.5 * sin(t * 2.4 + phase)
            val a = (0.06f + 0.34f * (twinkle * twinkle).toFloat()) * b
            if (config.rainbow) hueColor((keySeed * 47 % 360).toFloat(), a)
            else base(0f, a)
        }
        LightingMode.REACTIVE, LightingMode.RIPPLE -> {
            var best: Color? = null
            var bestAlpha = 0f
            for (press in presses) {
                val ageMs = nowMs - press.atMs
                if (ageMs < 0 || ageMs > 900) continue
                val dx = (xFrac - press.xFrac) * 1.6f
                val dy = yFrac - press.yFrac
                val dist = sqrt(dx * dx + dy * dy)
                val alpha = if (config.lighting == LightingMode.REACTIVE) {
                    // Soft glow hugging the pressed key, fading out.
                    (exp(-dist * dist * 90f) * exp(-ageMs / 380.0)).toFloat()
                } else {
                    // Expanding ring travelling away from the press.
                    val ringRadius = ageMs / 900f * 1.15f
                    val ring = exp(-abs(dist - ringRadius) * 14f)
                    (ring * exp(-ageMs / 650.0)).toFloat()
                } * 0.55f * b
                if (alpha > bestAlpha) {
                    bestAlpha = alpha
                    best = if (config.rainbow) {
                        hueColor(press.xFrac * 300f + ageMs * 0.12f, alpha)
                    } else {
                        Color(config.lightingColorArgb).copy(alpha = alpha.coerceIn(0f, 1f))
                    }
                }
            }
            // Faint idle wash so the board is not dead between presses.
            best ?: base(0f, 0.07f * b)
        }
    }
}

/**
 * Draws the tactile keycap treatment behind/above the flat key face:
 * base glow, bottom bevel wall, top gloss, milky translucency and the
 * lighting wash. The caller keeps layout size/gaps untouched.
 */
fun Modifier.tactileKeycap(
    config: TactileConfig,
    faceColor: Color,
    lighting: Color?,
    pressed: Boolean
): Modifier {
    if (!config.enabled) return this
    val material = keycapMaterial(config.keycap)
    return this.drawBehind {
        val corner = CornerRadius(material.cornerDp.dp.toPx())
        val bevelPx = material.bevelDp.dp.toPx() * if (pressed) 0.35f else 1f

        // Translucent base glow (Pudding / Stealth / Crystal).
        material.baseGlow?.let { glow ->
            val glowColor = (lighting?.copy(alpha = 0.55f) ?: glow.copy(alpha = 0.65f))
            drawRoundRect(
                color = glowColor,
                topLeft = Offset(-2.dp.toPx(), size.height - bevelPx - 1.dp.toPx()),
                size = Size(size.width + 4.dp.toPx(), bevelPx + 5.dp.toPx()),
                cornerRadius = corner
            )
        }

        // Bevel side wall: darker strip along the bottom edge = cap depth.
        if (bevelPx > 0.5f) {
            val wall = lerp(faceColor, Color.Black, 0.22f)
            drawRoundRect(
                color = wall,
                topLeft = Offset(0f, size.height - bevelPx),
                size = Size(size.width, bevelPx),
                cornerRadius = CornerRadius(corner.x, corner.y)
            )
            // Top edge highlight.
            drawLine(
                color = Color.White.copy(alpha = 0.35f),
                start = Offset(corner.x * 0.7f, 1.dp.toPx()),
                end = Offset(size.width - corner.x * 0.7f, 1.dp.toPx()),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Lighting wash under the legend.
        if (lighting != null && lighting.alpha > 0.01f) {
            drawRoundRect(color = lighting, cornerRadius = corner)
        }

        // Milky translucency (Frosted / Crystal).
        if (material.milkiness > 0f) {
            drawRoundRect(
                color = Color.White.copy(alpha = material.milkiness * 0.5f),
                cornerRadius = corner
            )
        }

        // Gloss: soft diagonal sheen across the top half.
        if (material.gloss > 0.02f) {
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = material.gloss * 0.55f),
                        Color.White.copy(alpha = 0f)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width * 0.7f, size.height * 0.75f)
                ),
                cornerRadius = corner
            )
        }

        // Ceramic blue-gray rim shadow.
        material.shadowTint?.let { tint ->
            drawRoundRect(
                color = tint.copy(alpha = 0.45f),
                cornerRadius = corner,
                style = Stroke(width = 1.2.dp.toPx())
            )
        }
    }
}
