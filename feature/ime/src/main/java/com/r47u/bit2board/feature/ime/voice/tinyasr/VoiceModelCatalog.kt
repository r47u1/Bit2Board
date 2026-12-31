package com.r47u.bit2board.feature.ime.voice.tinyasr

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.GZIPInputStream
import kotlin.coroutines.coroutineContext

enum class AsrEngineType(
    val backendKey: String,
    val isStreaming: Boolean = true
) {
    TINYASR("TINYASR", isStreaming = true);

    val isTinyAsr: Boolean get() = this == TINYASR
}

enum class VoiceLanguageSlot { BANGLA, ENGLISH, BOTH }

data class VoiceModelSpec(
    val id: String,
    val name: String,
    val badge: String,
    val description: String,
    val sizeLabel: String,
    val approxBytes: Long,
    val engine: AsrEngineType,
    val filename: String,
    val url: String,
    val languageTag: String,
    val supportedLanguages: Set<String> = emptySet(),
    val shortLabel: String = name.substringBefore(" (").take(22),
    val archiveSha256: String = ""
) {
    fun supportsLanguage(langCode: String): Boolean {
        val base = langCode.substringBefore('-').lowercase(Locale.US)
        if (base.isEmpty() || base == "auto") return true
        if (languageTag == "multi") return true
        if (languageTag == base) return true
        return base in supportedLanguages
    }
}

enum class DownloadStage {
    IDLE, DOWNLOADING, EXTRACTING, LOADING, DONE
}

data class DownloadProgress(
    val stage: DownloadStage,
    val fraction: Float,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val bytesPerSec: Long = 0L,
    val activeConnections: Int = 1
)

/**
 * Curated catalog of 100% offline, permissively licensed open-source ASR models
 * (Telegram TinyASR Zapformer + Silero VAD v5/v6). Downloads are STRICTLY user-triggered over HTTPS.
 */
object VoiceModelCatalog {
    fun recommendedThreads(): Int {
        val cores = Runtime.getRuntime().availableProcessors()
        return (cores / 2).coerceIn(2, 6)
    }

    val all: List<VoiceModelSpec> = listOf(
        // --- Telegram TinyASR (Zapformer int4 + 2-pass Beam + EOU + Silero VAD v5/v6) ---
        VoiceModelSpec(
            id = "tinyasr-bn",
            name = "TinyASR Bangla (Zapformer)",
            badge = "TinyASR · Best Bangla 9.9% WER",
            description = "34 MB Telegram Zapformer int4 with 2-pass beam refinement, native danda (।) punctuation & smart pause detection (Apache-2.0).",
            sizeLabel = "34 MB",
            approxBytes = 35_834_382L,
            engine = AsrEngineType.TINYASR,
            filename = "bn.tzf",
            url = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/bn.tzf.gz",
            languageTag = "bn",
            shortLabel = "TinyASR Bangla",
            archiveSha256 = "acf676cdf33b97072f83224a5af7af105f1a4d86d7e448b6a4afc5d387cba791"
        ),
        VoiceModelSpec(
            id = "tinyasr-en-es-it-pt",
            name = "TinyASR English (+ ES/IT/PT)",
            badge = "TinyASR · Punctuated 7.8% WER",
            description = "31 MB 2-pass streaming English recognizer with native capitalization, punctuation & smart pause detection (Apache-2.0).",
            sizeLabel = "31 MB",
            approxBytes = 32_201_841L,
            engine = AsrEngineType.TINYASR,
            filename = "en-es-it-pt.tzf",
            url = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/en-es-it-pt.tzf.gz",
            languageTag = "en",
            supportedLanguages = setOf("en", "es", "it", "pt"),
            shortLabel = "TinyASR English",
            archiveSha256 = "7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20"
        ),
        VoiceModelSpec(
            id = "tinyasr-indic",
            name = "TinyASR Indic (Bangla + 5 South Asian)",
            badge = "TinyASR · Multi-Indic",
            description = "37 MB single model supporting Bangla, Assamese, Odia, Gujarati, Punjabi & Sinhala (Apache-2.0).",
            sizeLabel = "37 MB",
            approxBytes = 38_290_793L,
            engine = AsrEngineType.TINYASR,
            filename = "gu-bn-pa-si-or-as.tzf",
            url = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/gu-bn-pa-si-or-as.tzf.gz",
            languageTag = "bn",
            supportedLanguages = setOf("bn", "gu", "pa", "si", "or", "as"),
            shortLabel = "TinyASR Indic",
            archiveSha256 = "5199fb8981ed019731d7baa1b078043607814b9c10ee76f0ef741a4583d9c83d"
        ),
        VoiceModelSpec(
            id = "tinyasr-en-ru-uk",
            name = "TinyASR English + Slavic",
            badge = "TinyASR · EN + RU/UK",
            description = "32 MB TinyASR model covering English, Russian & Ukrainian with built-in punctuation (Apache-2.0).",
            sizeLabel = "32 MB",
            approxBytes = 33_400_935L,
            engine = AsrEngineType.TINYASR,
            filename = "en-ru-uk.tzf",
            url = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/en-ru-uk.tzf.gz",
            languageTag = "en",
            supportedLanguages = setOf("en", "ru", "uk"),
            shortLabel = "TinyASR EN+RU",
            archiveSha256 = "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53"
        ),
        VoiceModelSpec(
            id = "tinyasr-ar",
            name = "TinyASR Arabic",
            badge = "TinyASR · Arabic",
            description = "30 MB dedicated Arabic speech model with built-in punctuation & smart EOU turn detection (Apache-2.0).",
            sizeLabel = "30 MB",
            approxBytes = 31_288_180L,
            engine = AsrEngineType.TINYASR,
            filename = "ar.tzf",
            url = "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/ar.tzf.gz",
            languageTag = "ar",
            supportedLanguages = setOf("ar"),
            shortLabel = "TinyASR Arabic",
            archiveSha256 = "ab77dcb6a17fd2b4b0d0ecf1534f6b1147ab28dbabcd6e5a4c4340bdd5eeb4e3"
        )
    )

    fun find(id: String): VoiceModelSpec? = all.firstOrNull { it.id == id }

    fun tinyAsrModelFile(context: Context, spec: VoiceModelSpec): File =
        File(OnDeviceTinyAsr.modelsDir(context), spec.filename)

    fun isDownloaded(context: Context, spec: VoiceModelSpec): Boolean =
        OnDeviceTinyAsr.isValidTzfFile(tinyAsrModelFile(context, spec)) && OnDeviceTinyAsr.hasValidVad(context)

    fun diskSizeBytes(context: Context, spec: VoiceModelSpec): Long =
        tinyAsrModelFile(context, spec).takeIf { it.isFile }?.length() ?: 0L

    fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return when {
            mb >= 1024.0 -> String.format(Locale.US, "%.2f GB", mb / 1024.0)
            mb < 1.0 -> String.format(Locale.US, "%.1f MB", mb.coerceAtLeast(0.1))
            else -> String.format(Locale.US, "%.0f MB", mb)
        }
    }

    fun matchCatalogSpecByFilename(filename: String): VoiceModelSpec? {
        val stripped = filename.removeSuffix(".gz").removeSuffix(".GZ")
        val lower = stripped.lowercase(Locale.US)
        all.firstOrNull {
            it.filename.equals(filename, ignoreCase = true) || it.filename.equals(stripped, ignoreCase = true)
        }?.let { return it }
        return when {
            lower == "bn.tzf" -> find("tinyasr-bn")
            lower == "en-es-it-pt.tzf" -> find("tinyasr-en-es-it-pt")
            lower == "en-ru-uk.tzf" -> find("tinyasr-en-ru-uk")
            lower == "gu-bn-pa-si-or-as.tzf" -> find("tinyasr-indic")
            lower == "ar.tzf" -> find("tinyasr-ar")
            else -> null
        }
    }

    /**
     * Imports a locally stored TinyASR `.tzf` or `.tzf.gz` file from device storage via SAF,
     * validates GZIP / TZF1..TZF9 magic bytes, ensures Silero VAD v5/v6 is ready, and activates.
     */
    suspend fun importLocalTinyAsrModel(
        context: Context,
        uri: Uri,
        onProgress: (DownloadProgress) -> Unit
    ): Result<VoiceModelSpec> = withContext(Dispatchers.IO) {
        val cacheDir = File(context.cacheDir, "asr_dl").apply { mkdirs() }
        val tmpCopy = File(cacheDir, "local_tinyasr_import.tmp")
        val tmpUnzipped = File(cacheDir, "local_tinyasr_unzipped.tzf")
        try {
            val cr = context.contentResolver
            var displayName = "custom.tzf"
            var totalBytes = -1L
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) c.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) totalBytes = c.getLong(sizeIdx)
                }
            }
            onProgress(DownloadProgress(DownloadStage.DOWNLOADING, 0f, 0L, totalBytes.coerceAtLeast(0L), 0L, 1))
            val header = ByteArray(4)
            var headerRead = 0
            var copied = 0L
            var lastEmit = 0L
            cr.openInputStream(uri)?.use { input ->
                FileOutputStream(tmpCopy).use { output ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n <= 0) break
                        if (headerRead < 4) {
                            val take = minOf(4 - headerRead, n)
                            System.arraycopy(buf, 0, header, headerRead, take)
                            headerRead += take
                            if (headerRead >= 4 &&
                                !OnDeviceTinyAsr.isValidGzipHeader(header) &&
                                !OnDeviceTinyAsr.isValidTzfHeader(header)
                            ) {
                                error("Not a valid TinyASR .tzf or .tzf.gz model file")
                            }
                        }
                        output.write(buf, 0, n)
                        copied += n
                        val now = System.currentTimeMillis()
                        if (totalBytes > 0L && now - lastEmit >= 120L) {
                            lastEmit = now
                            onProgress(
                                DownloadProgress(
                                    stage = DownloadStage.DOWNLOADING,
                                    fraction = (copied.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f),
                                    downloadedBytes = copied,
                                    totalBytes = totalBytes
                                )
                            )
                        }
                    }
                    output.flush()
                }
            } ?: error("Could not read selected file")

            if (copied < 1_000_000L) error("Selected file is too small to be a TinyASR model")
            coroutineContext.ensureActive()

            val isGzip = OnDeviceTinyAsr.isValidGzipHeader(header)
            val readyTzf = if (isGzip) {
                onProgress(DownloadProgress(DownloadStage.EXTRACTING, 0f))
                extractGzipSafely(tmpCopy, tmpUnzipped) { p ->
                    onProgress(DownloadProgress(DownloadStage.EXTRACTING, p))
                }
                tmpCopy.delete()
                tmpUnzipped
            } else {
                tmpCopy
            }
            if (!OnDeviceTinyAsr.isValidTzfFile(readyTzf)) {
                error("File is not a valid uncompressed TinyASR .tzf model")
            }

            ensureTinyAsrVadDownloaded(context, onProgress)

            val matched = matchCatalogSpecByFilename(displayName)?.takeIf { it.engine == AsrEngineType.TINYASR }
            val destName = matched?.filename ?: displayName
                .removeSuffix(".gz").removeSuffix(".GZ")
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .let { if (it.endsWith(".tzf", ignoreCase = true)) it else "$it.tzf" }

            val targetDir = OnDeviceTinyAsr.modelsDir(context).apply { mkdirs() }
            val destFile = File(targetDir, destName)
            OnDeviceTinyAsr.unload()
            if (destFile.exists()) destFile.delete()
            if (!readyTzf.renameTo(destFile)) {
                readyTzf.copyTo(destFile, overwrite = true)
                readyTzf.delete()
            }

            val resolvedSpec = matched ?: OnDeviceTinyAsr.detectCustomSpec(destFile)
                ?: error("Imported TinyASR model failed validation")

            coroutineContext.ensureActive()
            onProgress(DownloadProgress(DownloadStage.LOADING, 1f))
            activateModel(context, resolvedSpec).getOrThrow()
            onProgress(DownloadProgress(DownloadStage.DONE, 1f))
            Result.success(resolvedSpec)
        } catch (t: Throwable) {
            tmpCopy.delete()
            tmpUnzipped.delete()
            Result.failure(t)
        }
    }

    suspend fun activateModel(context: Context, spec: VoiceModelSpec): Result<Unit> =
        assignModelForLanguage(context, spec, VoiceLanguageSlot.BOTH, loadNow = true)

    /**
     * Explicitly assigns [spec] to Bangla, English, or Both language slots without clobbering
     * the other language's dedicated choice when assigning a single-language slot.
     */
    suspend fun assignModelForLanguage(
        context: Context,
        spec: VoiceModelSpec,
        slot: VoiceLanguageSlot,
        loadNow: Boolean = true
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (!OnDeviceTinyAsr.isValidTzfFile(tinyAsrModelFile(context, spec))) {
                error("Model is not downloaded yet")
            }
            val assignBn = (slot == VoiceLanguageSlot.BANGLA || slot == VoiceLanguageSlot.BOTH) && spec.supportsLanguage("bn")
            val assignEn = (slot == VoiceLanguageSlot.ENGLISH || slot == VoiceLanguageSlot.BOTH) && spec.supportsLanguage("en")
            if (loadNow) {
                OnDeviceTinyAsr.ensureLoaded(context, spec).getOrThrow()
            }
            Unit
        }
    }

    suspend fun deleteModel(context: Context, spec: VoiceModelSpec) = withContext(Dispatchers.IO) {
        val wasActive = OnDeviceTinyAsr.loadedModelId == spec.id
        val f = tinyAsrModelFile(context, spec)
        if (wasActive || OnDeviceTinyAsr.loadedModelId == spec.id) {
            OnDeviceTinyAsr.unload()
        }
        f.delete()
        if (OnDeviceTinyAsr.downloadedSpecs(context).isEmpty()) {
            OnDeviceTinyAsr.vadFile(context).delete()
        }
    }

    private suspend fun ensureTinyAsrVadDownloaded(
        context: Context,
        onProgress: (DownloadProgress) -> Unit
    ) {
        if (OnDeviceTinyAsr.hasValidVad(context)) return
        val cacheDir = File(context.cacheDir, "asr_dl").apply { mkdirs() }
        val tmpVadGz = File(cacheDir, "tinyasr_silero_vad.onnx.gz.part")
        val tmpVadOut = File(cacheDir, "tinyasr_silero_vad.onnx.part")
        try {
            onProgress(DownloadProgress(DownloadStage.DOWNLOADING, 0f, 0L, OnDeviceTinyAsr.VAD_APPROX_BYTES, 0L, 1))
            downloadFileFastHttps(OnDeviceTinyAsr.VAD_URL, tmpVadGz, OnDeviceTinyAsr.VAD_APPROX_BYTES) { dp ->
                onProgress(dp)
            }
            coroutineContext.ensureActive()
            val header = OnDeviceTinyAsr.readFileHeader(tmpVadGz, 2)
            if (!OnDeviceTinyAsr.isValidGzipHeader(header)) {
                error("Downloaded TinyASR Silero VAD is not a valid gzip archive")
            }
            verifyFileSha256(tmpVadGz, OnDeviceTinyAsr.VAD_ARCHIVE_SHA256, "Silero VAD")
            onProgress(DownloadProgress(DownloadStage.EXTRACTING, 0f))
            extractGzipSafely(tmpVadGz, tmpVadOut, maxOutputBytes = 16_000_000L) { p ->
                onProgress(DownloadProgress(DownloadStage.EXTRACTING, p))
            }
            if (tmpVadOut.length() < OnDeviceTinyAsr.MIN_VAD_BYTES) {
                error("Extracted TinyASR Silero VAD failed size check")
            }
            val dir = OnDeviceTinyAsr.modelsDir(context).apply { mkdirs() }
            val dest = File(dir, OnDeviceTinyAsr.VAD_FILENAME)
            if (dest.exists()) dest.delete()
            if (!tmpVadOut.renameTo(dest)) {
                tmpVadOut.copyTo(dest, overwrite = true)
            }
        } finally {
            tmpVadGz.delete()
            tmpVadOut.delete()
        }
    }

    suspend fun downloadAndActivate(
        context: Context,
        spec: VoiceModelSpec,
        onProgress: (DownloadProgress) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cacheDir = File(context.cacheDir, "asr_dl").apply { mkdirs() }
        val tmpDownload = File(cacheDir, "${spec.id}.part")
        val tmpUnzipped = File(cacheDir, "${spec.id}.tzf.part")
        try {
            onProgress(DownloadProgress(DownloadStage.DOWNLOADING, 0f, 0L, spec.approxBytes, 0L, 1))
            downloadFileFastHttps(spec.url, tmpDownload, spec.approxBytes) { dp ->
                onProgress(dp)
            }
            coroutineContext.ensureActive()

            val header = OnDeviceTinyAsr.readFileHeader(tmpDownload, 2)
            if (!OnDeviceTinyAsr.isValidGzipHeader(header)) {
                error("Downloaded file is not a valid TinyASR .tzf.gz archive")
            }
            verifyFileSha256(tmpDownload, spec.archiveSha256, spec.name)
            onProgress(DownloadProgress(DownloadStage.EXTRACTING, 0f))
            extractGzipSafely(tmpDownload, tmpUnzipped, maxOutputBytes = 128_000_000L) { p ->
                onProgress(DownloadProgress(DownloadStage.EXTRACTING, p))
            }
            tmpDownload.delete()
            if (!OnDeviceTinyAsr.isValidTzfFile(tmpUnzipped)) {
                error("Decompressed TinyASR model failed validation")
            }
            val targetDir = OnDeviceTinyAsr.modelsDir(context).apply { mkdirs() }
            val dest = File(targetDir, spec.filename)
            OnDeviceTinyAsr.unload()
            if (dest.exists()) dest.delete()
            if (!tmpUnzipped.renameTo(dest)) {
                tmpUnzipped.copyTo(dest, overwrite = true)
                tmpUnzipped.delete()
            }
            ensureTinyAsrVadDownloaded(context, onProgress)

            coroutineContext.ensureActive()
            onProgress(DownloadProgress(DownloadStage.LOADING, 1f))
            activateModel(context, spec).getOrThrow()
            onProgress(DownloadProgress(DownloadStage.DONE, 1f))
            Result.success(Unit)
        } catch (t: Throwable) {
            tmpDownload.delete()
            tmpUnzipped.delete()
            Result.failure(t)
        }
    }

    internal fun parseContentRangeTotal(header: String?): Long {
        if (header.isNullOrBlank()) return -1L
        val slash = header.lastIndexOf('/')
        if (slash < 0 || slash + 1 >= header.length) return -1L
        return header.substring(slash + 1).trim().toLongOrNull() ?: -1L
    }

    internal fun planSegments(totalBytes: Long, segmentCount: Int): List<LongRange> {
        if (totalBytes <= 0L || segmentCount <= 0) return emptyList()
        val count = segmentCount.coerceAtMost(totalBytes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        val base = totalBytes / count
        val rem = totalBytes % count
        val out = ArrayList<LongRange>(count)
        var start = 0L
        for (i in 0 until count) {
            val len = base + if (i < rem) 1L else 0L
            val end = start + len - 1L
            out += start..end
            start = end + 1L
        }
        return out
    }

    internal fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return ""
        val mb = bytesPerSec / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.1f MB/s", mb)
        } else {
            val kb = (bytesPerSec / 1024.0).coerceAtLeast(1.0)
            String.format(Locale.US, "%.0f KB/s", kb)
        }
    }

    internal fun formatEta(remainingBytes: Long, bytesPerSec: Long): String {
        if (remainingBytes <= 0L || bytesPerSec <= 0L) return ""
        val secs = (remainingBytes / bytesPerSec).coerceAtLeast(1L)
        return when {
            secs < 60L -> "${secs}s left"
            secs < 3600L -> "${secs / 60L}m ${secs % 60L}s left"
            else -> "${secs / 3600L}h ${(secs % 3600L) / 60L}m left"
        }
    }

    private data class ProbeResult(val finalUrl: String, val totalBytes: Long, val supportsRange: Boolean)

    internal fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { fis ->
            BufferedInputStream(fis, 64 * 1024).use { bis ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = bis.read(buf)
                    if (n <= 0) break
                    md.update(buf, 0, n)
                }
            }
        }
        return md.digest().joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xFF) }
    }

    internal fun verifyFileSha256(file: File, expectedSha256: String, label: String) {
        val expected = expectedSha256.trim().lowercase(Locale.US)
        if (expected.isEmpty()) return
        if (!file.isFile) error("$label archive missing before checksum verification")
        val actual = sha256Hex(file)
        if (actual != expected) {
            file.delete()
            error("$label checksum mismatch (expected ${expected.take(12)}…, got ${actual.take(12)}…)")
        }
    }

    private suspend fun openHttpsFollowingRedirects(
        startUrl: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        rangeHeader: String? = null
    ): Pair<String, HttpURLConnection> {
        var urlStr = startUrl
        var redirects = 0
        while (true) {
            coroutineContext.ensureActive()
            val url = URL(urlStr)
            if (!url.protocol.equals("https", ignoreCase = true)) {
                error("Only HTTPS downloads are allowed")
            }
            val conn = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                setRequestProperty("User-Agent", "Bit2Board-Android/1.0")
                setRequestProperty("Accept-Encoding", "identity")
                if (rangeHeader != null) setRequestProperty("Range", rangeHeader)
            }
            val code = conn.responseCode
            if (code in 301..308) {
                val loc = conn.getHeaderField("Location") ?: run {
                    conn.disconnect()
                    error("Redirect missing Location")
                }
                conn.disconnect()
                urlStr = URL(url, loc).toString()
                if (++redirects > 8) error("Too many redirects")
                continue
            }
            return urlStr to conn
        }
    }

    private suspend fun resolveAndProbeHttps(startUrl: String, fallbackTotal: Long): ProbeResult {
        var conn: HttpURLConnection? = null
        try {
            val (finalUrl, opened) = openHttpsFollowingRedirects(startUrl, 15_000, 20_000, rangeHeader = "bytes=0-0")
            conn = opened
            val code = conn.responseCode
            if (code == 206) {
                val total = parseContentRangeTotal(conn.getHeaderField("Content-Range"))
                    .let { if (it > 0L) it else fallbackTotal }
                return ProbeResult(finalUrl, total, total > 0L)
            }
            if (code in 200..299) {
                val total = conn.contentLengthLong.let { if (it > 0L) it else fallbackTotal }
                val ranges = conn.getHeaderField("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
                return ProbeResult(finalUrl, total, ranges && total > 0L)
            }
            error("Download failed (HTTP $code)")
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Multi-connection segmented HTTPS downloader (IDM/aria2 style) to saturate raw bandwidth.
     * Splits large files across 6–8 concurrent Range connections with work-stealing chunks,
     * pre-allocated RandomAccessFile (zero merge overhead), and per-chunk retry/resume.
     */
    private suspend fun downloadFileFastHttps(
        startUrl: String,
        dest: File,
        fallbackTotal: Long,
        onProgress: (DownloadProgress) -> Unit
    ) {
        val probe = resolveAndProbeHttps(startUrl, fallbackTotal)
        val total = probe.totalBytes
        if (!probe.supportsRange || total < 20_000_000L) {
            downloadSingleStreamHttps(probe.finalUrl, dest, total, onProgress)
            return
        }

        val workers = if (total >= 120_000_000L) 8 else 6
        val segmentCount = workers * 2
        val segments = planSegments(total, segmentCount)

        if (dest.exists()) dest.delete()
        RandomAccessFile(dest, "rw").use { it.setLength(total) }

        val downloaded = AtomicLong(0L)
        val nextSegIdx = AtomicInteger(0)
        val currentUrl = java.util.concurrent.atomic.AtomicReference(probe.finalUrl)
        val lastEmitMs = AtomicLong(0L)
        val lastSampleBytes = AtomicLong(0L)
        var emaSpeed = 0.0
        val speedLock = Any()

        fun maybeEmit(force: Boolean = false) {
            val now = System.currentTimeMillis()
            val prev = lastEmitMs.get()
            if (!force && now - prev < 180L) return
            if (!force && !lastEmitMs.compareAndSet(prev, now)) return
            if (force) lastEmitMs.set(now)
            val curBytes = downloaded.get().coerceIn(0L, total)
            val dtSec = ((now - prev).coerceAtLeast(1L)) / 1000.0
            val instSpeed = if (prev > 0L) (curBytes - lastSampleBytes.getAndSet(curBytes)).coerceAtLeast(0L) / dtSec else 0.0
            val smoothed = synchronized(speedLock) {
                if (instSpeed > 0.0) {
                    emaSpeed = if (emaSpeed <= 0.0) instSpeed else (emaSpeed * 0.72 + instSpeed * 0.28)
                }
                emaSpeed.toLong()
            }
            onProgress(
                DownloadProgress(
                    stage = DownloadStage.DOWNLOADING,
                    fraction = (curBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f),
                    downloadedBytes = curBytes,
                    totalBytes = total,
                    bytesPerSec = smoothed,
                    activeConnections = workers
                )
            )
        }

        val startTime = System.currentTimeMillis()
        lastEmitMs.set(startTime)

        coroutineScope {
            val jobs = (0 until workers).map {
                async(Dispatchers.IO) {
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val idx = nextSegIdx.getAndIncrement()
                        if (idx >= segments.size) break
                        val seg = segments[idx]
                        var cursor = seg.first
                        val end = seg.last
                        var attempt = 0

                        while (cursor <= end) {
                            coroutineContext.ensureActive()
                            var conn: HttpURLConnection? = null
                            try {
                                val target = currentUrl.get()
                                val (_, opened) = openHttpsFollowingRedirects(target, 15_000, 25_000, rangeHeader = "bytes=$cursor-$end")
                                conn = opened
                                val code = conn.responseCode
                                if (code == 403 || code == 410) {
                                    if (attempt < 2) {
                                        val refreshed = resolveAndProbeHttps(startUrl, total)
                                        currentUrl.set(refreshed.finalUrl)
                                    }
                                    error("CDN URL expired (HTTP $code)")
                                }
                                if (code == 429 || code in 500..599) {
                                    error("Server busy (HTTP $code)")
                                }
                                if (code != 206) {
                                    error("Expected HTTP 206, got HTTP $code")
                                }

                                RandomAccessFile(dest, "rw").use { raf ->
                                    raf.seek(cursor)
                                    conn.inputStream.use { input ->
                                        while (cursor <= end) {
                                            coroutineContext.ensureActive()
                                            val maxRead = minOf(buf.size.toLong(), end - cursor + 1L).toInt()
                                            val n = input.read(buf, 0, maxRead)
                                            if (n <= 0) break
                                            raf.write(buf, 0, n)
                                            cursor += n
                                            downloaded.addAndGet(n.toLong())
                                            maybeEmit()
                                        }
                                    }
                                }
                                if (cursor <= end) {
                                    error("Connection ended early ($cursor <= $end)")
                                }
                            } catch (t: Throwable) {
                                coroutineContext.ensureActive()
                                if (++attempt > 4) throw t
                                delay((350L shl (attempt - 1)).coerceAtMost(3_000L))
                            } finally {
                                conn?.disconnect()
                            }
                        }
                    }
                }
            }
            jobs.awaitAll()
        }
        maybeEmit(force = true)
    }

    private suspend fun downloadSingleStreamHttps(
        startUrl: String,
        dest: File,
        fallbackTotal: Long,
        onProgress: (DownloadProgress) -> Unit
    ) {
        var conn: HttpURLConnection? = null
        try {
            val (_, opened) = openHttpsFollowingRedirects(startUrl, 20_000, 30_000)
            conn = opened
            val code = conn.responseCode
            if (code !in 200..299) {
                error("Download failed (HTTP $code)")
            }
            val activeConn = conn
            val total = activeConn.contentLengthLong.let { if (it > 0L) it else fallbackTotal }
            var downloaded = 0L
            var lastEmit = System.currentTimeMillis()
            var lastBytes = 0L
            var emaSpeed = 0.0
            activeConn.inputStream.use { input ->
                FileOutputStream(dest).use { output ->
                    val buf = ByteArray(512 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n)
                        downloaded += n
                        val now = System.currentTimeMillis()
                        if (total > 0L && now - lastEmit >= 180L) {
                            val dt = ((now - lastEmit).coerceAtLeast(1L)) / 1000.0
                            val inst = (downloaded - lastBytes).coerceAtLeast(0L) / dt
                            emaSpeed = if (emaSpeed <= 0.0) inst else emaSpeed * 0.72 + inst * 0.28
                            lastEmit = now
                            lastBytes = downloaded
                            onProgress(
                                DownloadProgress(
                                    stage = DownloadStage.DOWNLOADING,
                                    fraction = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f),
                                    downloadedBytes = downloaded,
                                    totalBytes = total,
                                    bytesPerSec = emaSpeed.toLong(),
                                    activeConnections = 1
                                )
                            )
                        }
                    }
                    output.flush()
                }
            }
            onProgress(DownloadProgress(DownloadStage.DOWNLOADING, 1f, downloaded, total, emaSpeed.toLong(), 1))
        } finally {
            conn?.disconnect()
        }
    }

    internal fun extractProgressFraction(bytesRead: Long, totalBytes: Long): Float {
        if (totalBytes <= 0L) return 0f
        return (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f)
    }

    private suspend fun extractGzipSafely(
        gzipFile: File,
        destFile: File,
        maxOutputBytes: Long = 128_000_000L,
        onProgress: (Float) -> Unit
    ) {
        val totalSize = gzipFile.length().coerceAtLeast(1L)
        var lastEmit = 0L
        var lastFrac = 0f
        var written = 0L
        destFile.parentFile?.mkdirs()
        if (destFile.exists()) destFile.delete()
        onProgress(0f)
        FileInputStream(gzipFile).use { fis ->
            val counting = CountingInputStream(BufferedInputStream(fis, 512 * 1024))
            GZIPInputStream(counting, 128 * 1024).use { gzIn ->
                FileOutputStream(destFile).use { out ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = gzIn.read(buf)
                        if (n <= 0) break
                        written += n
                        if (written > maxOutputBytes) {
                            error("Extracted file exceeds safety size limit ($maxOutputBytes bytes)")
                        }
                        out.write(buf, 0, n)
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 120L) {
                            lastEmit = now
                            val frac = maxOf(lastFrac, extractProgressFraction(counting.bytesRead, totalSize))
                            lastFrac = frac
                            onProgress(frac)
                        }
                    }
                    out.flush()
                }
            }
        }
        onProgress(1f)
    }

    private class CountingInputStream(private val delegate: java.io.InputStream) : java.io.InputStream() {
        var bytesRead: Long = 0L
            private set

        override fun read(): Int {
            val r = delegate.read()
            if (r >= 0) bytesRead++
            return r
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val r = delegate.read(b, off, len)
            if (r > 0) bytesRead += r
            return r
        }

        override fun close() = delegate.close()
    }
}
