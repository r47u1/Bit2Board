package com.r47u.bit2board.common.tactile

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Synthesized mechanical-switch key sounds — no audio assets.
 *
 * Profile characters were tuned from measurements of the reference
 * recording (per-profile spectral centroid / high-frequency share /
 * decay / relative loudness): linears sit darker and softer
 * (centroid ~2.4–3.0 kHz), clickies brighter with a strong snap
 * (3.2–3.9 kHz), buckling spring brightest with a long ring.
 *
 * Every profile voices the wide keys distinctly, as requested:
 * space = deep hollow thock, backspace = higher short sharp snap,
 * enter = firm distinct bottom-out, shift = its own lighter clack.
 * The snap is kept bright and forward, not muffled/body-heavy.
 */
object TactileSoundSynth {

    const val SAMPLE_RATE = 44100
    private const val DURATION_MS = 170

    private data class Params(
        val bodyHz: Double,
        val snapGain: Double,
        val clickHz: Double,
        val clickGain: Double,
        val decayMs: Double,
        val thockGain: Double,
        val gain: Double,
        val tactileBump: Boolean = false,
        val springRing: Boolean = false
    )

    private fun paramsFor(profile: SoundProfile): Params = when (profile) {
        SoundProfile.OFF -> Params(200.0, 0.0, 2000.0, 0.0, 50.0, 0.0, 0.0)
        SoundProfile.CREAM_LINEAR -> Params(210.0, 0.35, 2600.0, 0.10, 95.0, 0.55, 0.80)
        SoundProfile.PANDA_TACTILE -> Params(240.0, 0.30, 2400.0, 0.08, 70.0, 0.50, 0.75, tactileBump = true)
        SoundProfile.ALPACA_SMOOTH -> Params(260.0, 0.45, 3000.0, 0.12, 55.0, 0.35, 1.00)
        SoundProfile.TURQUOISE_LINEAR -> Params(200.0, 0.32, 2500.0, 0.09, 80.0, 0.50, 0.60)
        SoundProfile.DEEP_INK -> Params(170.0, 0.40, 2300.0, 0.10, 65.0, 0.75, 0.85)
        SoundProfile.LIGHT_INK -> Params(300.0, 0.55, 3400.0, 0.16, 60.0, 0.30, 0.90)
        SoundProfile.HEAVY_LINEAR -> Params(190.0, 0.45, 2700.0, 0.12, 50.0, 0.80, 1.10)
        SoundProfile.SOFT_TACTILE -> Params(250.0, 0.50, 3200.0, 0.14, 55.0, 0.45, 0.95, tactileBump = true)
        SoundProfile.CRISP_CLICKY -> Params(320.0, 0.80, 4200.0, 0.50, 45.0, 0.25, 1.08)
        SoundProfile.HEAVY_CLICKY -> Params(280.0, 0.90, 3800.0, 0.55, 50.0, 0.50, 1.10)
        SoundProfile.BUCKLING_SPRING -> Params(360.0, 1.00, 4600.0, 0.60, 90.0, 0.20, 0.85, springRing = true)
        SoundProfile.VINTAGE_CLICKY -> Params(340.0, 0.85, 4000.0, 0.50, 75.0, 0.30, 0.95)
        SoundProfile.THOCKY_DOME -> Params(150.0, 0.60, 3000.0, 0.20, 60.0, 1.00, 1.12)
    }

    private data class RoleVoice(
        val freqScale: Double,
        val decayScale: Double,
        val snapScale: Double,
        val thockScale: Double,
        val clickScale: Double,
        val hollowEcho: Boolean = false
    )

    private fun voiceFor(role: TactileKeyRole): RoleVoice = when (role) {
        TactileKeyRole.LETTER -> RoleVoice(1.00, 1.00, 1.00, 1.00, 1.00)
        // Deep, hollow, longer — the big stabilized key.
        TactileKeyRole.SPACE -> RoleVoice(0.52, 1.70, 0.55, 1.55, 0.60, hollowEcho = true)
        // Higher, shorter, sharper than a letter.
        TactileKeyRole.BACKSPACE -> RoleVoice(1.55, 0.55, 1.40, 0.45, 1.25)
        // Firm bottom-out, clearly lower and heavier than backspace.
        TactileKeyRole.ENTER -> RoleVoice(0.78, 1.15, 0.95, 1.25, 1.35)
        TactileKeyRole.SHIFT -> RoleVoice(1.22, 0.80, 1.10, 0.70, 1.05)
        TactileKeyRole.MODIFIER -> RoleVoice(1.10, 0.85, 1.00, 0.80, 1.00)
    }

    /**
     * Renders one keypress as mono float PCM in [-1, 1].
     * Deterministic per (profile, role) so playback can cache buffers.
     */
    fun render(profile: SoundProfile, role: TactileKeyRole): FloatArray {
        val frames = SAMPLE_RATE * DURATION_MS / 1000
        val out = FloatArray(frames)
        if (profile == SoundProfile.OFF) return out
        val p = paramsFor(profile)
        val v = voiceFor(role)
        val bodyHz = p.bodyHz * v.freqScale
        val decayMs = p.decayMs * v.decayScale
        val snapGain = p.snapGain * v.snapScale
        val thockGain = p.thockGain * v.thockScale
        val clickGain = p.clickGain * v.clickScale

        // Deterministic noise (xorshift) — same buffer every render.
        var state = (profile.ordinal * 2654435761L + role.ordinal * 40503L + 0x9E3779B9L).toInt()
        fun noise(): Double {
            state = state xor (state shl 13)
            state = state xor (state ushr 17)
            state = state xor (state shl 5)
            return state / Int.MAX_VALUE.toDouble()
        }

        var prevNoise = 0.0
        var peak = 0.0
        for (i in 0 until frames) {
            val t = i.toDouble() / SAMPLE_RATE
            val tMs = t * 1000.0

            // Bright snap: high-passed noise burst, very fast decay.
            val n = noise()
            val hp = n - prevNoise
            prevNoise = n
            val snap = hp * snapGain * exp(-tMs / 7.0)

            // Click partial (clicky profiles): short high sine ping.
            val click = sin(2 * PI * p.clickHz * v.freqScale * t) *
                clickGain * exp(-tMs / 16.0)

            // Body/thock: fundamental + soft harmonic, profile decay.
            val bodyEnv = exp(-tMs / decayMs)
            val body = (sin(2 * PI * bodyHz * t) +
                0.35 * sin(2 * PI * bodyHz * 2.02 * t + 0.4)) *
                thockGain * bodyEnv

            // Tactile bump: a second, softer thump just after the snap.
            val bump = if (p.tactileBump && tMs > 11.0) {
                sin(2 * PI * bodyHz * 1.35 * (t - 0.011)) *
                    thockGain * 0.45 * exp(-(tMs - 11.0) / (decayMs * 0.7))
            } else 0.0

            // Buckling-spring metallic ring.
            val ring = if (p.springRing) {
                (sin(2 * PI * 5200.0 * t) + 0.5 * sin(2 * PI * 7100.0 * t)) *
                    0.16 * exp(-tMs / 70.0)
            } else 0.0

            // Spacebar hollow cavity: faint delayed body reflection.
            val echo = if (v.hollowEcho && tMs > 26.0) {
                sin(2 * PI * bodyHz * 0.94 * (t - 0.026)) *
                    thockGain * 0.35 * exp(-(tMs - 26.0) / (decayMs * 0.9))
            } else 0.0

            // 1 ms attack ramp avoids a digital tick on top of the snap.
            val attack = min(1.0, tMs / 1.0)
            val sample = (snap + click + body + bump + ring + echo) * attack
            out[i] = sample.toFloat()
            val a = kotlin.math.abs(sample)
            if (a > peak) peak = a
        }
        if (peak > 0.0) {
            val scale = (0.88 * p.gain / peak).coerceAtMost(1.6)
            for (i in out.indices) {
                out[i] = (out[i] * scale).toFloat().coerceIn(-1f, 1f)
            }
        }
        return out
    }
}
