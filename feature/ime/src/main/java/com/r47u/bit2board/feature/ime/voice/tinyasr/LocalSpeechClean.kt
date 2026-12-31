package com.r47u.bit2board.feature.ime.voice.tinyasr

/**
 * Local offline dictation cleanup (no AI, no internet): removes English/Bangla
 * hesitation fillers, hyphen stutters, repeated words/pairs, Whisper noise tags,
 * Dolphin/SenseVoice inline control tags (<bn><BD><asr><0.00>), optional spoken
 * punctuation phrases, and normalizes punctuation spacing including Bangla danda (।).
 */
object LocalSpeechClean {
    private val EN_FILLERS = listOf(
        "u+m+", "u+h+m*", "e+r+m*", "a+h+", "h+m+",
        "you know", "i mean", "sort of", "kind of"
    )
    // Only unambiguous standalone hesitation syllables for Bangla (never strip real words like "মানে" or "আসলে").
    private val BN_FILLERS = listOf(
        "উম+", "উহ+", "আম্ম+", "এএ+", "হুম+", "ইয়ে", "ইয়ে"
    )
    private val NOISE_TAGS = Regex("""(\[[^\]]{1,40}\]|\([^)]{1,40}\)|♪+|🎵+)""")
    // Dolphin, SenseVoice & Whisper ONNX special control/timestamp/language tokens like <bn>, <BD>, <asr>, <0.00>, <|bn|>
    private val CONTROL_TAGS = Regex("""<\|?[^\s<>]{1,28}\|?>""")

    private val EN_NEW_LINE_CMD = Regex("""(?<![\p{L}\p{N}])(?:new line|next line)(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE)
    private val EN_QUESTION_CMD = Regex("""(?<![\p{L}\p{N}])question mark(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE)
    private val EN_EXCLAMATION_CMD = Regex("""(?<![\p{L}\p{N}])exclamation (?:mark|point)(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE)

    private val BN_NEW_LINE_CMD = Regex("""(^|[\s,।!?])(?:নতুন লাইন|নিউ লাইন)(?=$|[\s,।!?])""")
    private val BN_QUESTION_CMD = Regex("""(^|[\s,।!?])(?:প্রশ্নবোধক চিহ্ন|কোয়েশ্চেন মার্ক)(?=$|[\s,।!?])""")
    private val BN_EXCLAMATION_CMD = Regex("""(^|[\s,।!?])(?:বিস্ময়সূচক চিহ্ন|আশ্চর্যবোধক চিহ্ন)(?=$|[\s,।!?])""")

    private fun fillersFor(lang: String): List<String> = when (lang.substringBefore('-').lowercase()) {
        "en" -> EN_FILLERS
        "bn" -> BN_FILLERS
        else -> emptyList()
    }

    /** Strips Dolphin/SenseVoice inline tokens (e.g. `<bn><BD><asr><0.00>`) cleanly from raw ASR transcripts. */
    fun stripControlTags(raw: String): String {
        if ('<' !in raw) return raw.trim()
        return CONTROL_TAGS.replace(raw, " ")
            .replace(Regex("[ \\t]+"), " ")
            .trim()
    }

    /** Applies unambiguous spoken punctuation/newline voice commands without colliding with regular nouns. */
    fun normalizeSpokenPunctuation(text: String, lang: String): String {
        var t = text
        val baseLang = lang.substringBefore('-').lowercase()
        if (baseLang == "bn") {
            t = BN_QUESTION_CMD.replace(t) { m -> "${m.groupValues[1]}?" }
            t = BN_EXCLAMATION_CMD.replace(t) { m -> "${m.groupValues[1]}!" }
            t = BN_NEW_LINE_CMD.replace(t) { "\n" }
        }
        t = EN_QUESTION_CMD.replace(t, "?")
        t = EN_EXCLAMATION_CMD.replace(t, "!")
        t = EN_NEW_LINE_CMD.replace(t, "\n")
        // Clean spaces around newlines while keeping valid newlines intact
        t = t.replace(Regex("""[ \t]*\n+[ \t]*"""), "\n")
        return t.trim()
    }

    /** True when English ASR output lacks sentence-ending punctuation and looks raw/unformatted for OnlinePunctuation. */
    fun needsEnglishPunctuation(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val words = trimmed.split(Regex("\\s+")).count { it.isNotEmpty() }
        if (words < 2) return false
        if (trimmed.any { it in ".?!,;:" }) return false
        return true
    }

    fun clean(text: String, lang: String, spokenPunctuation: Boolean = false): String {
        var t = stripControlTags(NOISE_TAGS.replace(text, " "))
        if (t.isEmpty()) return t
        val baseLang = lang.substringBefore('-').lowercase()

        // Normalize decomposed Bangla O-kar / AU-kar without touching precomposed য়/ড়/ঢ়
        if (baseLang == "bn") {
            t = t.replace("\u09C7\u09BE", "\u09CB").replace("\u09C7\u09D7", "\u09CC")
        }

        if (spokenPunctuation) {
            t = normalizeSpokenPunctuation(t, baseLang)
            if (t.isEmpty()) return t
        }

        // Hyphen stutters: "I-I went" -> "I went"
        t = Regex("(?<![\\p{L}\\p{N}])([\\p{L}]{1,3})-\\1(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE).replace(t, "$1")

        if (baseLang == "bn") {
            for (f in fillersFor(baseLang)) {
                t = Regex("(^|[\\s,।!?])$f(?=$|[\\s,।!?])\\s*,?").replace(t, "$1 ")
            }
        } else {
            for (f in fillersFor(baseLang)) {
                t = Regex("(?<![\\p{L}\\p{N}-])$f(?![\\p{L}\\p{N}-])\\s*,?", RegexOption.IGNORE_CASE).replace(t, " ")
            }
        }

        // Preserve deliberate line breaks while cleaning spaces per line
        val lines = t.split('\n').mapNotNull { rawLine ->
            var line = dropRepeats(rawLine)
            line = line.replace(Regex("[ \\t]+"), " ")
                .replace(Regex("\\s+([,.!?;:।॥…])"), "$1")
                .replace(Regex("([,;:])\\s*(?=[.!?।॥…])"), "")
                .replace(Regex(",\\s*,+"), ",")
                .replace(Regex("[।॥]\\s*\\.+"), "।")
                .replace(Regex("(?<!\\.)\\.+\\s*([।॥?!])"), "$1")
                .replace(Regex("([?!])\\s*\\.(?!\\.)"), "$1")
                .replace(Regex("[।॥](?:\\s*[।॥])+"), "।")
                .trim()
                .trimStart(',', ' ')
            if (line.isEmpty()) return@mapNotNull null
            if (baseLang == "en") {
                line = normalizeAllCapsEnglish(line, capitalizeFirst = false)
            }
            if (baseLang != "bn" && baseLang != "en" && rawLine.trim().firstOrNull()?.isUpperCase() == true) {
                line = line.replaceFirstChar { it.uppercase() }
            }
            line
        }
        return lines.joinToString("\n")
    }

    /**
     * Converts ALL-CAPS English ASR transcripts (such as LibriSpeech-trained Zipformer models
     * whose vocabulary only has A-Z) into natural sentence/lowercase text while preserving "I"
     * and contractions ("I'm", "I've", "I'll", "I'd"). Mixed-case input is left untouched.
     */
    fun normalizeAllCapsEnglish(text: String, capitalizeFirst: Boolean = true): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return trimmed
        var upperCount = 0
        var lowerCount = 0
        for (c in trimmed) {
            if (c in 'A'..'Z') upperCount++
            else if (c in 'a'..'z') lowerCount++
        }
        // Only touch true ALL-CAPS ASR outputs (>= 2 uppercase Latin letters, zero lowercase)
        if (lowerCount > 0 || upperCount < 2) return trimmed

        var out = trimmed.lowercase(java.util.Locale.US)
        // Restore pronoun "I" and contractions ("I'm", "I've", "I'll", "I'd")
        out = Regex("\\bi(?=('(?:m|ve|ll|d)\\b)|\\b)").replace(out, "I")
        // Capitalize after sentence-ending punctuation
        out = Regex("([.!?]\\s+)([a-z])").replace(out) { m ->
            m.groupValues[1] + m.groupValues[2].uppercase(java.util.Locale.US)
        }
        if (capitalizeFirst) {
            out = out.replaceFirstChar { if (it in 'a'..'z') it.uppercase(java.util.Locale.US) else it.toString() }
        }
        return out
    }

    private fun dropRepeats(text: String): String {
        val w = text.split(' ').filter { it.isNotEmpty() }.toMutableList()
        fun key(s: String) = s.trim(',', '.', '!', '?', ';', ':', '।').lowercase()
        var i = 0
        while (i < w.size) {
            if (i + 3 < w.size && key(w[i]) == key(w[i + 2]) && key(w[i + 1]) == key(w[i + 3]) && key(w[i]).isNotEmpty()) {
                w.removeAt(i); w.removeAt(i)
                continue
            }
            if (i + 1 < w.size && key(w[i]).isNotEmpty() && key(w[i]) == key(w[i + 1]) && !key(w[i]).all { it.isDigit() }) {
                w.removeAt(i)
                continue
            }
            i++
        }
        return w.joinToString(" ")
    }
}
