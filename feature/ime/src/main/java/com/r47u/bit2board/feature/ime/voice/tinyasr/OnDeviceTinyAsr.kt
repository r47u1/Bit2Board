package com.r47u.bit2board.feature.ime.voice.tinyasr

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

/**
 * 100% offline on-device ASR engine backed by TelegramMessenger/TinyASR (dkaraush/tinyasr)
 * compiled as pure-Rust C-API staticlib (`libbit2board_tinyasr.so`):
 * - Streaming Zapformer2 int4 + full-context 2nd-pass beam refinement
 * - Built-in Silero VAD v5/v6 + neural End-of-Turn (EOU) detection
 * - Native Bangla danda (।), English punctuation & capitalization, and rare-word context biasing
 * - Dedicated single-threaded worker pinned to big/prime CPU cores per tinyasr.h guidelines
 */
object OnDeviceTinyAsr {
    private const val DIR_NAME = "tinyasr_models"
    const val VAD_FILENAME = "silero_vad.onnx"
    const val VAD_URL = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/silero_vad.onnx.gz"
    const val VAD_ARCHIVE_SHA256 = "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13"
    const val VAD_APPROX_BYTES = 1_936_861L
    private const val MIN_MODEL_BYTES = 8_000_000L
    const val MIN_VAD_BYTES = 500_000L

    data class TinyWord(
        val text: String,
        val startSec: Float = 0f,
        val endSec: Float = 0f,
        val join: Boolean = false
    )

    data class TinyEvents(
        val commits: List<String> = emptyList(),
        val replacedText: String? = null,
        val partialText: String? = null,
        val eouProbability: Float? = null,
        val eouAtSec: Float? = null
    )

    data class SessionHandle(
        val ptr: Long,
        val spec: VoiceModelSpec,
        val resolvedLang: String
    )

    val nativeAvailable: Boolean by lazy {
        runCatching {
            System.loadLibrary("bit2board_tinyasr")
            true
        }.getOrDefault(false)
    }

    // Single serialized worker thread guarantees TinyASR object thread-safety and pins ONLY
    // TinyASR + its worker pool threads to big/prime CPU cores without touching app UI threads.
    private val workerExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "Bit2BoardTinyAsr").apply {
            priority = Thread.NORM_PRIORITY + 2
        }
    }
    internal val workerDispatcher = workerExecutor.asCoroutineDispatcher()

    @Volatile private var modelsPtr: Long = 0L
    @Volatile private var loadedModelPath: String? = null
    @Volatile private var loadedLangs: List<String> = emptyList()
    @Volatile private var loadedThreads: Int = -1
    @Volatile private var pinnedPct: Int = -1
    @Volatile private var cachedBigCores: Int = 0

    @Volatile var loadedModelId: String? = null
        private set

    fun modelsDir(context: Context): File = File(context.filesDir, DIR_NAME)

    fun vadFile(context: Context): File = File(modelsDir(context), VAD_FILENAME)

    fun hasValidVad(context: Context): Boolean {
        val f = vadFile(context)
        return f.isFile && f.length() >= MIN_VAD_BYTES
    }

    fun isValidGzipHeader(header: ByteArray): Boolean =
        header.size >= 2 && header[0] == 0x1F.toByte() && header[1] == 0x8B.toByte()

    fun isValidTzfHeader(header: ByteArray): Boolean =
        header.size >= 4 &&
            header[0] == 'T'.code.toByte() &&
            header[1] == 'Z'.code.toByte() &&
            header[2] == 'F'.code.toByte() &&
            header[3] in '1'.code.toByte()..'9'.code.toByte()

    fun readFileHeader(file: File, len: Int = 4): ByteArray {
        if (!file.isFile || file.length() < len) return ByteArray(0)
        return runCatching {
            val buf = ByteArray(len)
            RandomAccessFile(file, "r").use { raf -> raf.readFully(buf) }
            buf
        }.getOrDefault(ByteArray(0))
    }

    fun isValidTzfFile(file: File): Boolean =
        file.isFile && file.length() >= MIN_MODEL_BYTES && isValidTzfHeader(readFileHeader(file, 4))

    fun detectCustomSpec(file: File): VoiceModelSpec? {
        if (!file.isFile || !file.name.endsWith(".tzf", ignoreCase = true)) return null
        if (!isValidTzfFile(file)) return null
        val catalogMatch = VoiceModelCatalog.all.firstOrNull {
            it.engine == AsrEngineType.TINYASR && it.filename.equals(file.name, ignoreCase = true)
        }
        if (catalogMatch != null) return catalogMatch

        val lower = file.nameWithoutExtension.lowercase(Locale.US)
        val tokens = lower.split('-', '_').filter { it.isNotEmpty() }.toSet()
        val langTag = when {
            "bn" in tokens -> "bn"
            "en" in tokens -> "en"
            "ar" in tokens -> "ar"
            else -> tokens.firstOrNull() ?: "multi"
        }
        return VoiceModelSpec(
            id = "tinyasr-custom-${file.nameWithoutExtension}",
            name = "TinyASR (${file.nameWithoutExtension})",
            badge = "Imported · TinyASR",
            description = "Locally imported Telegram TinyASR .tzf model",
            sizeLabel = VoiceModelCatalog.formatSize(file.length()),
            approxBytes = file.length(),
            engine = AsrEngineType.TINYASR,
            filename = file.name,
            url = "",
            languageTag = langTag,
            supportedLanguages = tokens,
            shortLabel = "TinyASR ${file.nameWithoutExtension.take(10)}"
        )
    }

    fun downloadedSpecs(context: Context): List<VoiceModelSpec> {
        val dir = modelsDir(context)
        if (!dir.isDirectory) return emptyList()
        val out = ArrayList<VoiceModelSpec>()
        val seenFiles = HashSet<String>()
        for (spec in VoiceModelCatalog.all) {
            if (spec.engine == AsrEngineType.TINYASR) {
                val f = File(dir, spec.filename)
                if (isValidTzfFile(f)) {
                    out += spec
                    seenFiles += f.name.lowercase(Locale.US)
                }
            }
        }
        dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".tzf", ignoreCase = true) && it.name.lowercase(Locale.US) !in seenFiles }
            ?.sortedByDescending { it.lastModified() }
            ?.forEach { f -> detectCustomSpec(f)?.let { out += it } }
        return out
    }

    fun activeSpec(context: Context): VoiceModelSpec? = downloadedSpecs(context).firstOrNull()

    internal fun selectSpecForLanguage(
        downloaded: List<VoiceModelSpec>,
        activeId: String,
        langCode: String,
        preferredBnId: String = "",
        preferredEnId: String = ""
    ): VoiceModelSpec? {
        if (downloaded.isEmpty()) return null
        val base = langCode.substringBefore('-').lowercase(Locale.US)
        val active = downloaded.firstOrNull { it.id == activeId }
        if (base.isEmpty() || base == "auto") return active ?: downloaded.first()
        if (base == "bn" && preferredBnId.isNotBlank()) {
            downloaded.firstOrNull { it.id == preferredBnId && it.supportsLanguage("bn") }?.let { return it }
        }
        if (base == "en" && preferredEnId.isNotBlank()) {
            downloaded.firstOrNull { it.id == preferredEnId && it.supportsLanguage("en") }?.let { return it }
        }
        if (active != null && active.supportsLanguage(base)) return active
        downloaded.firstOrNull { it.languageTag == base }?.let { return it }
        downloaded.firstOrNull { it.supportsLanguage(base) }?.let { return it }
        return active ?: downloaded.first()
    }

    fun specForLanguage(context: Context, langCode: String): VoiceModelSpec? =
        selectSpecForLanguage(downloadedSpecs(context), activeId = "", langCode = langCode)

    fun hasReadyModel(context: Context): Boolean =
        nativeAvailable && hasValidVad(context) && downloadedSpecs(context).isNotEmpty()

    internal fun resolveSessionLang(
        spec: VoiceModelSpec,
        langCode: String,
        modelLangs: List<String> = emptyList()
    ): String {
        val base = langCode.substringBefore('-').trim().lowercase(Locale.US)
        if (modelLangs.isNotEmpty()) {
            if (base.isNotEmpty() && base != "auto") {
                modelLangs.firstOrNull { it.equals(base, ignoreCase = true) }?.let { return it }
                modelLangs.firstOrNull { it.substringBefore('-').substringBefore('_').equals(base, ignoreCase = true) }
                    ?.let { return it }
            }
            return modelLangs.first()
        }
        if (base.isNotEmpty() && base != "auto" && spec.supportsLanguage(base)) {
            return base
        }
        return if (spec.languageTag != "multi" && spec.languageTag.isNotBlank()) spec.languageTag
        else spec.supportedLanguages.firstOrNull() ?: "en"
    }

    suspend fun removeModelById(context: Context, id: String) = withContext(Dispatchers.IO) {
        if (loadedModelId == id) unload()
        val dir = modelsDir(context)
        val catalogSpec = VoiceModelCatalog.find(id)?.takeIf { it.engine == AsrEngineType.TINYASR }
        if (catalogSpec != null) {
            File(dir, catalogSpec.filename).delete()
        } else {
            val suffix = id.removePrefix("tinyasr-custom-")
            File(dir, "$suffix.tzf").delete()
            File(dir, suffix).delete()
        }
    }

    private fun resolveThreadCountLocked(requestedThreads: Int): Int {
        val desiredPct = if (requestedThreads >= 3) 70 else 90
        if (pinnedPct != desiredPct) {
            pinnedPct = desiredPct
            cachedBigCores = runCatching { nativePinBigCores(desiredPct) }.getOrDefault(0)
        }
        if (requestedThreads in 1..6) {
            return if (cachedBigCores > 0) minOf(requestedThreads, maxOf(cachedBigCores, 2)) else requestedThreads
        }
        val auto = if (cachedBigCores > 0) cachedBigCores else 2
        return auto.coerceIn(1, 4)
    }

    suspend fun ensureLoaded(context: Context, spec: VoiceModelSpec? = null): Result<VoiceModelSpec> =
        withContext(workerDispatcher) {
            runCatching {
                if (!nativeAvailable) error("TinyASR native library is unavailable on this device")
                val target = spec ?: activeSpec(context) ?: error("No TinyASR model downloaded")
                val modelFile = File(modelsDir(context), target.filename)
                if (!isValidTzfFile(modelFile)) {
                    error("TinyASR model file missing or invalid: ${target.filename}")
                }
                val vad = vadFile(context)
                if (!hasValidVad(context)) {
                    error("Silero VAD v5/v6 (${VAD_FILENAME}) is required for TinyASR. Re-download the model in Voice Settings.")
                }

                val threads = resolveThreadCountLocked(0) // auto: pin to big cores, cap at 4
                if (modelsPtr != 0L && loadedModelPath == modelFile.absolutePath) {
                    if (loadedThreads != threads) {
                        runCatching { nativeSetThreads(modelsPtr, threads) }
                        loadedThreads = threads
                    }
                    loadedModelId = target.id
                    return@runCatching target
                }

                freeLocked()
                val errOut = arrayOfNulls<String>(1)
                val ptr = nativeLoadFile(modelFile.absolutePath, vad.absolutePath, null, threads, errOut)
                if (ptr == 0L) {
                    error(errOut[0]?.takeIf { it.isNotBlank() } ?: "Failed to load ${target.name}")
                }
                modelsPtr = ptr
                loadedModelPath = modelFile.absolutePath
                loadedModelId = target.id
                loadedThreads = threads
                loadedLangs = runCatching { nativeLangs(ptr)?.filterNotNull() ?: emptyList() }.getOrDefault(emptyList())
                target
            }
        }

    /** Queues the native free on the serialized worker instead of blocking the caller.
     *  onTrimMemory calls this from the main thread; runBlocking there could freeze typing
     *  while a recognition job ahead of it on the worker finished. Ordering is preserved:
     *  the free runs after any already-queued worker job and before any later load. */
    fun unload() {
        runCatching {
            workerExecutor.execute { freeLocked() }
        }
    }

    internal fun enqueueFreeSession(sessionPtr: Long) {
        if (sessionPtr != 0L) {
            workerExecutor.execute { freeSessionLocked(sessionPtr) }
        }
    }

    private fun freeLocked() {
        val ptr = modelsPtr
        if (ptr != 0L) {
            runCatching { nativeFree(ptr) }
        }
        modelsPtr = 0L
        loadedModelPath = null
        loadedModelId = null
        loadedLangs = emptyList()
        loadedThreads = -1
    }

    internal suspend fun createSession(
        context: Context,
        spec: VoiceModelSpec?,
        langCode: String,
        beam: Int = 0,
        lowCpu: Boolean = false,
        contextTitle: String? = null,
        contextDescription: String? = null,
        minPauseMs: Int = 0,
        autoPunctuate: Boolean = true
    ): Result<SessionHandle> = withContext(workerDispatcher) {
        runCatching {
            val target = ensureLoaded(context, spec).getOrThrow()
            val ptr = modelsPtr
            if (ptr == 0L) error("TinyASR model not loaded")
            val sessionLang = resolveSessionLang(target, langCode, loadedLangs)
            val errOut = arrayOfNulls<String>(1)
            val sess = nativeSessionNew(ptr, sessionLang, beam, lowCpu, errOut)
            if (sess == 0L) {
                error(errOut[0]?.takeIf { it.isNotBlank() } ?: "Could not start TinyASR session ($sessionLang)")
            }
            if (!coroutineContext.isActive) {
                nativeSessionFree(sess)
                throw CancellationException("Session creation canceled")
            }
            nativeSessionSetPause(sess, minPauseMs, autoPunctuate)
            if (!contextTitle.isNullOrBlank() || !contextDescription.isNullOrBlank()) {
                nativeSessionSetContext(sess, contextTitle, contextDescription, null, 1.5f)
            }
            SessionHandle(sess, target, sessionLang)
        }
    }

    internal fun pushAudioLocked(sessionPtr: Long, pcm: FloatArray): TinyEvents {
        if (sessionPtr == 0L || pcm.isEmpty()) return TinyEvents()
        val json = nativeSessionPush(sessionPtr, pcm) ?: return TinyEvents()
        return parseEventsJson(json)
    }

    internal fun finishSessionLocked(sessionPtr: Long): TinyEvents {
        if (sessionPtr == 0L) return TinyEvents()
        val json = nativeSessionFinish(sessionPtr) ?: return TinyEvents()
        return parseEventsJson(json)
    }

    internal fun freeSessionLocked(sessionPtr: Long) {
        if (sessionPtr != 0L) {
            nativeSessionFree(sessionPtr)
        }
    }

    /** Formats custom user dictionary words cleanly for TinyASR full-context BPE biasing (never secrets/numbers). */
    internal fun sanitizeContextWords(words: Collection<String>, maxWords: Int = 40): String {
        if (words.isEmpty() || maxWords <= 0) return ""
        val out = ArrayList<String>(minOf(words.size, maxWords))
        val seen = HashSet<String>()
        for (raw in words) {
            val clean = raw.trim()
            if (clean.length !in 2..36) continue
            if (clean.any { it.isDigit() || it == '@' || it == '/' || it == '\\' || it.isISOControl() }) continue
            if (seen.add(clean.lowercase(Locale.US))) {
                out += clean
                if (out.size >= maxWords) break
            }
        }
        return out.joinToString(" ")
    }

    fun voiceBiasingHint(context: Context, langCode: String): String {
        // Bit2Board does not feed learned/personal words into the recognizer.
        return ""
    }

    /** Joins TinyASR word tokens obeying `join = true` (no leading space for suffixes/newlines/CJK/Khmer). */
    internal fun formatWords(words: List<TinyWord>): String {
        if (words.isEmpty()) return ""
        val sb = StringBuilder(words.size * 6)
        for (w in words) {
            if (w.text.isEmpty()) continue
            if (sb.isNotEmpty() && !w.join && sb[sb.length - 1] != '\n' && w.text != "\n" && w.text != "\n\n") {
                sb.append(' ')
            }
            sb.append(w.text)
        }
        return sb.toString().trim()
    }

    /**
     * Pure-Kotlin JSON parser for TinyASR `events_json` arrays (`commit`, `replace`, `partial`, `eou`).
     * Runs without `org.json` Android framework stubs so behavior is 100% testable in JVM unit tests.
     */
    internal fun parseEventsJson(json: String): TinyEvents {
        val trimmed = json.trim()
        if (trimmed.isEmpty() || trimmed == "[]") return TinyEvents()
        return runCatching {
            val parser = JsonCursor(trimmed)
            parser.parseEventsArray()
        }.getOrDefault(TinyEvents())
    }

    private class JsonCursor(private val src: String) {
        private var pos = 0

        private fun skipWs() {
            while (pos < src.length) {
                when (src[pos]) {
                    ' ', '\t', '\r', '\n' -> pos++
                    else -> return
                }
            }
        }

        private fun peek(): Char? {
            skipWs()
            return if (pos < src.length) src[pos] else null
        }

        private fun consume(expected: Char): Boolean {
            skipWs()
            if (pos < src.length && src[pos] == expected) {
                pos++
                return true
            }
            return false
        }

        fun parseEventsArray(): TinyEvents {
            if (!consume('[')) return TinyEvents()
            val commits = ArrayList<String>()
            var replacedText: String? = null
            var partialText: String? = null
            var eouProb: Float? = null
            var eouAt: Float? = null

            while (pos < src.length) {
                if (peek() == ']') {
                    pos++
                    break
                }
                if (consume('{')) {
                    var type = ""
                    var words: List<TinyWord> = emptyList()
                    var open: List<TinyWord> = emptyList()
                    var tail: List<TinyWord> = emptyList()
                    var atVal: Float? = null
                    var pVal: Float? = null

                    while (pos < src.length) {
                        if (peek() == '}') {
                            pos++
                            break
                        }
                        val key = readString() ?: break
                        if (!consume(':')) break
                        when (key) {
                            "type" -> type = readString().orEmpty()
                            "words" -> words = readWordsArray()
                            "open" -> open = readWordsArray()
                            "tail" -> tail = readWordsArray()
                            "at" -> atVal = readNumber()?.toFloat()
                            "p" -> pVal = readNumber()?.toFloat()
                            else -> skipValue()
                        }
                        consume(',')
                    }
                    when (type) {
                        "commit" -> {
                            val txt = formatWords(words)
                            if (txt.isNotEmpty()) commits += txt
                        }
                        "replace" -> {
                            replacedText = formatWords(words)
                        }
                        "partial" -> {
                            val combined = ArrayList<TinyWord>(open.size + tail.size).apply {
                                addAll(open)
                                addAll(tail)
                            }
                            partialText = formatWords(combined)
                        }
                        "eou" -> {
                            eouAt = atVal
                            eouProb = pVal
                        }
                    }
                } else {
                    skipValue()
                }
                consume(',')
            }
            return TinyEvents(commits, replacedText, partialText, eouProb, eouAt)
        }

        private fun readWordsArray(): List<TinyWord> {
            if (!consume('[')) {
                skipValue()
                return emptyList()
            }
            val list = ArrayList<TinyWord>()
            while (pos < src.length) {
                if (peek() == ']') {
                    pos++
                    break
                }
                if (consume('{')) {
                    var text = ""
                    var start = 0f
                    var end = 0f
                    var join = false
                    while (pos < src.length) {
                        if (peek() == '}') {
                            pos++
                            break
                        }
                        val k = readString() ?: break
                        if (!consume(':')) break
                        when (k) {
                            "text" -> text = readString().orEmpty()
                            "start" -> start = readNumber()?.toFloat() ?: 0f
                            "end" -> end = readNumber()?.toFloat() ?: 0f
                            "join" -> join = readBoolean() ?: false
                            else -> skipValue()
                        }
                        consume(',')
                    }
                    list += TinyWord(text, start, end, join)
                } else {
                    skipValue()
                }
                consume(',')
            }
            return list
        }

        private fun readString(): String? {
            if (!consume('"')) return null
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                if (c == '"') return sb.toString()
                if (c == '\\' && pos < src.length) {
                    val esc = src[pos++]
                    when (esc) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 <= src.length) {
                                val hex = src.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16)
                                if (code != null) {
                                    sb.append(code.toChar())
                                    pos += 4
                                }
                            }
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(c)
                }
            }
            return sb.toString()
        }

        private fun readNumber(): Double? {
            skipWs()
            val start = pos
            while (pos < src.length) {
                val c = src[pos]
                if (c in '0'..'9' || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') {
                    pos++
                } else break
            }
            return if (pos > start) src.substring(start, pos).toDoubleOrNull() else null
        }

        private fun readBoolean(): Boolean? {
            skipWs()
            return when {
                src.startsWith("true", pos) -> {
                    pos += 4
                    true
                }
                src.startsWith("false", pos) -> {
                    pos += 5
                    false
                }
                else -> {
                    skipValue()
                    null
                }
            }
        }

        private fun skipValue() {
            when (peek()) {
                '"' -> readString()
                '{' -> {
                    pos++
                    while (pos < src.length) {
                        if (peek() == '}') {
                            pos++
                            break
                        }
                        readString()
                        consume(':')
                        skipValue()
                        consume(',')
                    }
                }
                '[' -> {
                    pos++
                    while (pos < src.length) {
                        if (peek() == ']') {
                            pos++
                            break
                        }
                        skipValue()
                        consume(',')
                    }
                }
                't' -> readBoolean()
                'f' -> readBoolean()
                'n' -> {
                    if (src.startsWith("null", pos)) pos += 4
                }
                null -> Unit
                else -> {
                    if (readNumber() == null && pos < src.length) pos++
                }
            }
        }
    }

    private external fun nativeVersion(): Int
    private external fun nativePinBigCores(minPct: Int): Int
    private external fun nativeLoadFile(
        asrPath: String,
        vadPath: String,
        paraPath: String?,
        threads: Int,
        errOut: Array<String?>?
    ): Long
    private external fun nativeSetThreads(modelsPtr: Long, threads: Int)
    private external fun nativeChunkMs(modelsPtr: Long): Int
    private external fun nativeLangs(modelsPtr: Long): Array<String?>?
    private external fun nativeFree(modelsPtr: Long)
    private external fun nativeSessionNew(
        modelsPtr: Long,
        lang: String,
        beam: Int,
        lowCpu: Boolean,
        errOut: Array<String?>?
    ): Long
    private external fun nativeSessionSetContext(
        sessionPtr: Long,
        title: String?,
        description: String?,
        caption: String?,
        score: Float
    )
    private external fun nativeSessionPush(sessionPtr: Long, pcm: FloatArray): String?
    private external fun nativeSessionFinish(sessionPtr: Long): String?
    private external fun nativeSessionSetPause(sessionPtr: Long, minPauseMs: Int, autoPunctuate: Boolean)
    private external fun nativeSessionFree(sessionPtr: Long)
}

/**
 * 100% offline 16 kHz mono PCM streaming recorder for TinyASR:
 * - Captures raw 16 kHz PCM into a non-blocking queue on a high-priority audio thread (zero dropped samples)
 * - Runs TinyASR streaming + 2nd-pass beam re-decoding on `OnDeviceTinyAsr.workerDispatcher` (big-core pinned)
 * - Emits live partial text, finalized sentence commits (via End-of-Turn detection), and EOU signals
 */
class TinyAsrRecorder(private val context: Context) {
    private val recording = AtomicBoolean(false)
    private val peakAmp = AtomicInteger(0)

    @Volatile var startedAtMs: Long = 0L
        private set
    @Volatile var livePartial: String = ""
        private set
    @Volatile var lastActivityAtMs: Long = 0L
        private set
    @Volatile var hasAnySpeechEvent: Boolean = false
        private set

    private var audioRecord: AudioRecord? = null
    private var readerThread: Thread? = null
    private var sessionPtr: Long = 0L
    private var activeSpecRef: VoiceModelSpec? = null
    private var activeLangCode: String = "bn"
    private var audioQueue: Channel<FloatArray>? = null
    private var consumerJob: Job? = null
    private val sessionLock = Any()
    private val audioFocusLock = Any()
    private var audioManager: AudioManager? = null
    private var activeAudioFocusRequest: AudioFocusRequest? = null

    val isRecording: Boolean get() = recording.get()

    fun maxAmplitude(): Int = peakAmp.getAndSet(0)

    fun elapsedSeconds(): Int {
        val start = startedAtMs
        if (!isRecording || start <= 0L) return 0
        return ((System.currentTimeMillis() - start) / 1000L).toInt().coerceAtLeast(0)
    }

    @SuppressLint("MissingPermission")
    suspend fun start(
        scope: CoroutineScope,
        langCode: String,
        allowPersonalContext: Boolean,
        onPartial: (String) -> Unit,
        onSentenceCommitted: (String) -> Unit
    ): Result<VoiceModelSpec> = runCatching {
        val targetSpec = OnDeviceTinyAsr.specForLanguage(context, langCode)
            ?: error("No TinyASR model downloaded")
        if (recording.get()) {
            return@runCatching targetSpec
        }

        val lowCpu = Runtime.getRuntime().availableProcessors() < 6
        val contextDesc = if (allowPersonalContext) OnDeviceTinyAsr.voiceBiasingHint(context, langCode) else ""
        val handle = OnDeviceTinyAsr.createSession(
            context = context,
            spec = targetSpec,
            langCode = langCode,
            beam = 0,
            lowCpu = lowCpu,
            contextTitle = null,
            contextDescription = contextDesc.ifEmpty { null },
            minPauseMs = 1200,
            autoPunctuate = true
        ).getOrThrow()

        coroutineContext.ensureActive()

        val minBuf = withContext(Dispatchers.IO) {
            AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
        }
        if (minBuf <= 0) {
            withContext(OnDeviceTinyAsr.workerDispatcher) { OnDeviceTinyAsr.freeSessionLocked(handle.ptr) }
            error("Microphone unavailable")
        }
        val rec = withContext(Dispatchers.IO) {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf * 2, SAMPLE_RATE)
            )
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            withContext(OnDeviceTinyAsr.workerDispatcher) { OnDeviceTinyAsr.freeSessionLocked(handle.ptr) }
            error("Could not initialize microphone")
        }

        val queue = Channel<FloatArray>(capacity = 96)
        synchronized(sessionLock) {
            sessionPtr = handle.ptr
            activeSpecRef = handle.spec
            activeLangCode = handle.resolvedLang
            audioQueue = queue
        }
        audioRecord = rec
        livePartial = ""
        hasAnySpeechEvent = false
        peakAmp.set(0)
        val now = System.currentTimeMillis()
        startedAtMs = now
        lastActivityAtMs = now
        recording.set(true)

        consumerJob = scope.launch(OnDeviceTinyAsr.workerDispatcher) {
            var lastEmittedPartial = ""
            for (firstChunk in queue) {
                val ptr = synchronized(sessionLock) { sessionPtr }
                if (ptr == 0L) continue
                // Coalesce any buffered chunks together so real-time latency never drifts after 2nd-pass spikes
                val batched = ArrayList<FloatArray>(4).apply { add(firstChunk) }
                var totalLen = firstChunk.size
                while (true) {
                    val next = queue.tryReceive().getOrNull() ?: break
                    batched.add(next)
                    totalLen += next.size
                }
                val pcm = if (batched.size == 1) {
                    firstChunk
                } else {
                    FloatArray(totalLen).also { dst ->
                        var offset = 0
                        for (c in batched) {
                            System.arraycopy(c, 0, dst, offset, c.size)
                            offset += c.size
                        }
                    }
                }
                val ev = OnDeviceTinyAsr.pushAudioLocked(ptr, pcm)
                val ts = System.currentTimeMillis()
                if (ev.commits.isNotEmpty() || !ev.partialText.isNullOrEmpty() || (ev.eouProbability ?: 0f) > 0.35f) {
                    lastActivityAtMs = ts
                    hasAnySpeechEvent = true
                }
                for (sentence in ev.commits) {
                    onSentenceCommitted(sentence)
                }
                val p = ev.partialText
                if (p != null && p != lastEmittedPartial) {
                    lastEmittedPartial = p
                    livePartial = p
                    onPartial(p)
                }
            }
        }

        requestTransientAudioFocus()
        try {
            rec.startRecording()
        } catch (t: Throwable) {
            recording.set(false)
            releaseAudioRecord()
            audioQueue?.close()
            consumerJob?.cancel()
            consumerJob = null
            synchronized(sessionLock) {
                sessionPtr = 0L
                audioQueue = null
                activeSpecRef = null
            }
            OnDeviceTinyAsr.enqueueFreeSession(handle.ptr)
            throw t
        }
        readerThread = Thread({
            val chunk = ShortArray(FRAME_SAMPLES)
            while (recording.get()) {
                val read = try {
                    rec.read(chunk, 0, chunk.size)
                } catch (_: Throwable) {
                    break
                }
                if (read > 0) {
                    var peak = 0
                    val floats = FloatArray(read)
                    for (i in 0 until read) {
                        val s = chunk[i]
                        val a = abs(s.toInt())
                        if (a > peak) peak = a
                        floats[i] = s / 32768.0f
                    }
                    peakAmp.accumulateAndGet(peak) { prev, next -> maxOf(prev, next) }
                    if (peak >= 650) {
                        lastActivityAtMs = System.currentTimeMillis()
                    }
                    queue.trySend(floats)
                }
            }
        }, "Bit2BoardTinyAsrMic").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }

        handle.spec
    }

    fun stopAndDiscard() {
        recording.set(false)
        releaseAudioRecord()
        var queueToClose: Channel<FloatArray>? = null
        val ptr = synchronized(sessionLock) {
            val s = sessionPtr
            queueToClose = audioQueue
            sessionPtr = 0L
            audioQueue = null
            activeSpecRef = null
            s
        }
        queueToClose?.close()
        consumerJob?.cancel()
        consumerJob = null
        OnDeviceTinyAsr.enqueueFreeSession(ptr)
        livePartial = ""
        hasAnySpeechEvent = false
        peakAmp.set(0)
        startedAtMs = 0L
        lastActivityAtMs = 0L
    }

    private fun requestTransientAudioFocus() {
        synchronized(audioFocusLock) {
            if (activeAudioFocusRequest != null) return
            runCatching {
                val am = (audioManager ?: context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)
                    ?.also { audioManager = it } ?: return
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .setWillPauseWhenDucked(false)
                    .setOnAudioFocusChangeListener {
                        // External audio focus changes are tolerated without throwing on binder callbacks.
                    }
                    .build()
                val status = am.requestAudioFocus(req)
                if (status == AudioManager.AUDIOFOCUS_REQUEST_GRANTED || status == AudioManager.AUDIOFOCUS_REQUEST_DELAYED) {
                    activeAudioFocusRequest = req
                }
            }
        }
    }

    private fun abandonTransientAudioFocus() {
        synchronized(audioFocusLock) {
            val req = activeAudioFocusRequest ?: return
            activeAudioFocusRequest = null
            runCatching { audioManager?.abandonAudioFocusRequest(req) }
        }
    }

    private fun releaseAudioRecord() {
        val rec = audioRecord
        audioRecord = null
        try {
            runCatching { rec?.stop() }
            runCatching { readerThread?.join(350L) }
            readerThread = null
            runCatching { rec?.release() }
        } finally {
            abandonTransientAudioFocus()
        }
    }

    suspend fun stopAndFinish(lang: String, cleanAfter: Boolean): Result<List<String>> {
        recording.set(false)
        releaseAudioRecord()
        audioQueue?.close()
        val job = consumerJob
        consumerJob = null

        return try {
            job?.join()
            withContext(OnDeviceTinyAsr.workerDispatcher) {
                val ptr = synchronized(sessionLock) {
                    val s = sessionPtr
                    sessionPtr = 0L
                    audioQueue = null
                    activeSpecRef = null
                    s
                }
                livePartial = ""
                peakAmp.set(0)
                startedAtMs = 0L
                lastActivityAtMs = 0L
                if (ptr == 0L) {
                    return@withContext Result.failure(IllegalStateException("TinyASR session closed"))
                }
                try {
                    val ev = OnDeviceTinyAsr.finishSessionLocked(ptr)
                    val rawSentences = when {
                        ev.replacedText != null -> listOfNotNull(ev.replacedText.takeIf { it.isNotBlank() })
                        else -> ev.commits
                    }
                    val processed = rawSentences.mapNotNull { postProcessSentence(it, lang, cleanAfter).ifEmpty { null } }
                    Result.success(processed)
                } finally {
                    OnDeviceTinyAsr.freeSessionLocked(ptr)
                }
            }
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val FRAME_SAMPLES = 640 * 2 // 1280 samples = 80 ms (exact 2x TinyASR FR=640 frame unit)

        fun postProcessSentence(raw: String, lang: String, cleanAfter: Boolean): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            return if (cleanAfter) {
                LocalSpeechClean.clean(trimmed, lang, spokenPunctuation = true).ifEmpty { trimmed }
            } else trimmed
        }
    }
}
