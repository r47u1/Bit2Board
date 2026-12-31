package com.r47u.bit2board.common.tactile

/**
 * Clean-room tactile theme configuration for the "Bit2Board Tactile Light"
 * custom theme: keycap material, per-key lighting and synthesized switch
 * sound. Pure Kotlin (no Android/Compose) so it can live in preferences,
 * be unit tested on the JVM, and be shared by the IME and the editor UI.
 */

enum class KeycapProfile(val id: String, val displayName: String) {
    CHICLET("chiclet", "Chiclet"),
    OEM("oem", "OEM"),
    SA_RETRO("sa_retro", "SA Retro"),
    DSA("dsa", "DSA"),
    FROSTED("frosted", "Frosted"),
    CRYSTAL("crystal", "Crystal"),
    CERAMIC("ceramic", "Ceramic"),
    PUDDING("pudding", "Pudding"),
    STEALTH("stealth", "Stealth");

    companion object {
        fun fromId(id: String?): KeycapProfile =
            entries.firstOrNull { it.id == id } ?: CHICLET
    }
}

enum class LightingMode(val id: String, val displayName: String, val animated: Boolean) {
    OFF("off", "Off", false),
    STATIC("static", "Static", false),
    BREATHING("breathing", "Breathing", true),
    WAVE("wave", "Wave", true),
    REACTIVE("reactive", "Reactive", true),
    RIPPLE("ripple", "Ripple", true),
    WATERFALL("waterfall", "Waterfall", true),
    STARLIGHT("starlight", "Starlight", true);

    companion object {
        fun fromId(id: String?): LightingMode =
            entries.firstOrNull { it.id == id } ?: REACTIVE
    }
}

enum class SoundProfile(val id: String, val displayName: String) {
    OFF("off", "Off"),
    CREAM_LINEAR("cream_linear", "Cream Linear"),
    PANDA_TACTILE("panda_tactile", "Panda Tactile"),
    ALPACA_SMOOTH("alpaca_smooth", "Alpaca Smooth"),
    TURQUOISE_LINEAR("turquoise_linear", "Turquoise Linear"),
    DEEP_INK("deep_ink", "Deep Ink"),
    LIGHT_INK("light_ink", "Light Ink"),
    HEAVY_LINEAR("heavy_linear", "Heavy Linear"),
    SOFT_TACTILE("soft_tactile", "Soft Tactile"),
    CRISP_CLICKY("crisp_clicky", "Crisp Clicky"),
    HEAVY_CLICKY("heavy_clicky", "Heavy Clicky"),
    BUCKLING_SPRING("buckling_spring", "Buckling Spring"),
    VINTAGE_CLICKY("vintage_clicky", "Vintage Clicky"),
    THOCKY_DOME("thocky_dome", "Thocky Dome");

    companion object {
        fun fromId(id: String?): SoundProfile =
            entries.firstOrNull { it.id == id } ?: OFF
    }
}

/** Which physical key was pressed; every profile voices these distinctly. */
enum class TactileKeyRole {
    LETTER, SPACE, BACKSPACE, ENTER, SHIFT, MODIFIER
}

/**
 * Persisted tactile settings. Defaults match the reference editor state
 * (Chiclet / Reactive rainbow / 100% brightness / 1.0x speed /
 * shine-through on / Cream Linear at 85%) but [enabled] defaults to false
 * so existing themes render exactly as before until the user applies
 * the tactile theme from the editor.
 */
data class TactileConfig(
    val enabled: Boolean = false,
    val keycap: KeycapProfile = KeycapProfile.CHICLET,
    val lighting: LightingMode = LightingMode.REACTIVE,
    /** ARGB; ignored when [rainbow] is true. */
    val lightingColorArgb: Int = DEFAULT_LIGHTING_COLOR,
    val rainbow: Boolean = true,
    val brightness: Float = 1.0f,
    val speed: Float = 1.0f,
    val shineThroughLegends: Boolean = true,
    val sound: SoundProfile = SoundProfile.OFF,
    val volumePercent: Int = 85
) {
    fun sanitized(): TactileConfig = copy(
        brightness = brightness.coerceIn(0f, 1f),
        speed = speed.coerceIn(0.25f, 3f),
        volumePercent = volumePercent.coerceIn(0, 100)
    )

    companion object {
        const val THEME_ID = "tactile_light"
        const val THEME_NAME = "Bit2Board Tactile Light"
        const val DEFAULT_LIGHTING_COLOR: Int = 0xFF7C4DFF.toInt()

        /** Editor starting point (sound armed, as in the reference). */
        val EDITOR_DEFAULT = TactileConfig(
            enabled = true,
            sound = SoundProfile.CREAM_LINEAR,
            volumePercent = 85
        )
    }
}

/** Lighting palette shown in the editor (rainbow first, then solids). */
object TactilePalette {
    /** Sentinel for the rainbow swatch. */
    const val RAINBOW = 0
    val solids: List<Int> = listOf(
        0xFFFFF3E0.toInt(), // warm white
        0xFFFF5722.toInt(), // orange
        0xFFFF1744.toInt(), // red-pink
        0xFF00E5FF.toInt(), // cyan
        0xFF2979FF.toInt(), // blue
        0xFF00E676.toInt(), // green
        0xFFFF4081.toInt(), // pink
        0xFFD500F9.toInt(), // magenta
        0xFF7C4DFF.toInt(), // violet
        0xFFFF9100.toInt(), // amber
        0xFFFFEA00.toInt()  // yellow
    )
}
