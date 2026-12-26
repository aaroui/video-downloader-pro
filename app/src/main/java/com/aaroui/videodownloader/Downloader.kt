package com.aaroui.videodownloader

import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class Preview(val title: String, val uploader: String, val thumbnail: String?, val duration: Int, val platform: String, val playlistCount: Int? = null, val unavailable: Int = 0)
data class Downloaded(val uri: String, val name: String, val mime: String, val bytes: Long, val timestamp: Long)
enum class Quality(val code: Int) { BEST(0), HD(1080), SD(720), LOW(480), AUDIO(-1) }

class Downloader(app: Application) : AndroidViewModel(app) {
    private val context = app.applicationContext
    private val prefs = context.getSharedPreferences("video_downloader", Context.MODE_PRIVATE)
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val cancelled = AtomicBoolean(false)
    @Volatile private var processId: String? = null
    private var initialized = false

    var input by mutableStateOf("")
    var language by mutableStateOf(prefs.getString("lang", "fr") ?: "fr")
        private set
    var appearance by mutableStateOf(prefs.getString("appearance", "system") ?: "system")
        private set
    var approved by mutableStateOf(false)
    var quality by mutableStateOf(Quality.BEST)
    var includeVideoPlaylist by mutableStateOf(false)
        private set
    var resolvingPlaylists by mutableStateOf(false)
        private set
    var preview by mutableStateOf<Preview?>(null)
        private set
    var history by mutableStateOf(readHistory())
        private set
    var busy by mutableStateOf("")
        private set
    var progress by mutableStateOf(0f)
        private set
    var youtubeProgress by mutableStateOf<TransferSnapshot?>(null)
        private set
    var index by mutableStateOf(0)
        private set
    var total by mutableStateOf(0)
        private set
    var notice by mutableStateOf("")
        private set
    var detail by mutableStateOf("")
        private set
    var engineVersion by mutableStateOf(prefs.getString("engine_version", "") ?: "")
        private set
    var engineUpdating by mutableStateOf(false)
        private set
    var engineStatus by mutableStateOf("")
        private set
    var engineDetail by mutableStateOf("")
        private set

    fun updateInput(value: String) {
        input = value.take(24000)
        preview = null
        notice = ""
        detail = ""
    }

    fun setPlaylistMode(value: Boolean) {
        includeVideoPlaylist = value
        preview = null
        notice = ""
        detail = ""
    }

    fun setLang(value: String) { language = value; prefs.edit().putString("lang", value).apply() }
    fun setTheme(value: String) { appearance = value; prefs.edit().putString("appearance", value).apply() }

    private fun onMain(block: () -> Unit) { main.post { block() } }
    private fun initialize() {
        if (!initialized) {
            YoutubeDL.init(context)
            FFmpeg.init(context)
            initialized = true
        }
    }

    private fun readEngineVersion(): String {
        val request = YoutubeDLRequest(emptyList<String>()).addOption("--version")
        val response = YoutubeDL.execute(request, redirectErrorStream = false)
        return response.out.lineSequence().map { it.trim() }
            .lastOrNull { it.matches(Regex("[0-9]{4}\\.[0-9]{1,2}\\.[0-9]{1,2}.*")) }
            ?: throw IllegalStateException("Could not verify yt-dlp version")
    }

    private fun rememberEngineVersion(version: String) {
        prefs.edit().putString("engine_version", version).apply()
        onMain { engineVersion = version }
    }

    // Called only by the single background worker, so no download runs during an update.
    private fun refreshEngine(force: Boolean = false) {
        initialize()
        val now = System.currentTimeMillis()
        val lastSuccess = prefs.getLong("last_engine_success", 0L)
        val lastAttempt = prefs.getLong("last_engine_attempt", 0L)
        if (!force && (now - lastSuccess < 24 * 60 * 60 * 1000L || now - lastAttempt < 15 * 60 * 1000L)) return
        prefs.edit().putLong("last_engine_attempt", now).apply()
        onMain { engineUpdating = true; engineStatus = ""; engineDetail = "" }

        // Keep the bundled or previously working core if the update is incompatible.
        val binary = File(File(File(context.noBackupFilesDir, YoutubeDL.baseName), YoutubeDL.ytdlpDirName), YoutubeDL.ytdlpBin)
        val backup = File(context.cacheDir, "yt-dlp-before-update")
        try {
            val before = readEngineVersion()
            rememberEngineVersion(before)
            binary.copyTo(backup, overwrite = true)
            YoutubeDL.updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
            val after = readEngineVersion()
            rememberEngineVersion(after)
            prefs.edit().putLong("last_engine_success", now).apply()
            onMain { engineStatus = if (after != before) "updated" else "up_to_date" }
        } catch (e: Exception) {
            try {
                if (backup.isFile && backup.length() > 0) {
                    binary.parentFile?.mkdirs()
                    backup.copyTo(binary, overwrite = true)
                }
                rememberEngineVersion(readEngineVersion())
            } catch (_: Exception) { /* Original error is retained below. */ }
            onMain { engineStatus = "update_failed"; engineDetail = EngineDiagnostics.format(e.message ?: e.javaClass.simpleName) }
        } finally {
            backup.delete()
            onMain { engineUpdating = false }
        }
    }

    fun updateEngine() {
        if (busy.isNotEmpty()) return
        busy = "engine"
        engineStatus = ""
        engineDetail = ""
        worker.execute {
            try { refreshEngine(force = true) }
            catch (e: Exception) { onMain { engineStatus = "update_failed"; engineDetail = errorMessage(e) } }
            finally { onMain { busy = "" } }
        }
    }

    private fun baseRequest(url: String) = YoutubeDLRequest(url)
        .addOption("--ignore-config")
        .addOption("--socket-timeout", 25)
        .addOption("--retries", 2)

    private fun request(url: String) = baseRequest(Links.singleVideoUrl(url))
        .addOption("--no-playlist")
        .addOption("--playlist-items", "1")

    private fun loadPlaylist(url: String): PlaylistInfo {
        // YouTube mixes are dynamic rather than a fixed list of videos.
        if (Links.youtubePlaylistId(url)?.startsWith("RD") == true)
            throw IllegalArgumentException("YouTube Mix is not a fixed playlist. Use a saved playlist instead.")
        val jobId = UUID.randomUUID().toString()
        processId = jobId
        try {
            if (cancelled.get()) throw InterruptedException("Cancelled")
            val req = baseRequest(url)
                .addOption("--yes-playlist")
                .addOption("--flat-playlist")
                .addOption("--skip-download")
                .addOption("--dump-single-json")
            val response = YoutubeDL.execute(req, jobId, redirectErrorStream = false)
            return PlaylistParser.parse(response.out)
        } finally {
            processId = null
        }
    }

    fun analyze() {
        if (busy.isNotEmpty()) return
        val url = Links.extract(input).firstOrNull() ?: run { notice = "invalid"; return }
        val playlistUrl = Links.playlistUrl(url, includeVideoPlaylist)
        cancelled.set(false)
        busy = "preview"
        preview = null
        notice = ""
        detail = ""
        worker.execute {
            try {
                refreshEngine()
                val data = if (playlistUrl != null) {
                    val playlist = loadPlaylist(playlistUrl)
                    Preview(playlist.title, playlist.uploader, playlist.thumbnail, 0, "YouTube",
                        playlist.urls.size, playlist.unavailable)
                } else {
                    val info = YoutubeDL.getInfo(request(url))
                    Preview(info.title ?: Links.platform(url).orEmpty(), info.uploader.orEmpty(),
                        info.thumbnail?.takeIf { it.startsWith("https://") }, info.duration, Links.platform(url).orEmpty())
                }
                onMain { preview = data }
            } catch (e: Exception) {
                onMain { notice = "preview_error"; detail = errorMessage(e) }
            } finally {
                onMain { busy = "" }
            }
        }
    }

    fun beginDownload() {
        if (busy.isNotEmpty()) return
        val links = Links.extract(input)
        if (links.isEmpty()) { notice = "invalid"; return }
        if (!approved) { notice = "rights"; return }
        val selected = quality
        val includePlaylists = includeVideoPlaylist
        cancelled.set(false)
        busy = "download"
        notice = ""
        detail = ""
        progress = 0f
        youtubeProgress = null
        total = links.size
        index = 1
        resolvingPlaylists = links.any { Links.playlistUrl(it, includePlaylists) != null }
        worker.execute {
            var successes = 0
            val errors = mutableListOf<String>()
            val expanded = linkedSetOf<String>()
            try {
                refreshEngine()
                val handledPlaylists = mutableSetOf<String>()
                for (url in links) {
                    if (cancelled.get()) break
                    val playlistUrl = Links.playlistUrl(url, includePlaylists)
                    if (playlistUrl == null) {
                        expanded.add(Links.singleVideoUrl(url))
                    } else if (handledPlaylists.add(playlistUrl)) {
                        try {
                            val playlist = loadPlaylist(playlistUrl)
                            expanded.addAll(playlist.urls)
                            if (playlist.unavailable > 0) errors.add("YouTube playlist: ${playlist.unavailable} unavailable video(s)")
                            if (playlist.urls.isEmpty()) errors.add("YouTube playlist: no available videos")
                        } catch (e: Exception) {
                            if (!cancelled.get()) errors.add("YouTube playlist: ${errorMessage(e)}")
                        }
                    }
                }
                onMain { resolvingPlaylists = false; total = expanded.size; index = if (expanded.isEmpty()) 0 else 1 }
                // Download and save each entry separately. A failure or cancellation does not erase previous entries.
                for ((position, url) in expanded.withIndex()) {
                    if (cancelled.get()) break
                    val jobId = UUID.randomUUID().toString()
                    val workDir = File(context.cacheDir, "job-$jobId")
                    try {
                        if (!workDir.mkdirs()) throw IllegalStateException("Unable to create temporary folder")
                        val tracker = if (Links.platform(url) == "YouTube") TransferProgress(selected == Quality.AUDIO, SystemClock.elapsedRealtime()) else null
                        val initialState = tracker?.snapshot
                        onMain { index = position + 1; progress = 0f; youtubeProgress = initialState }
                        val req = request(url)
                            .addOption("--newline")
                            .addOption("--no-mtime")
                            .addOption("--no-overwrites")
                            .addOption("--windows-filenames")
                            .addOption("-o", File(workDir, "%(title).120B.%(ext)s").absolutePath)
                        if (tracker != null) {
                            req.addOption("--progress")
                                .addOption("--progress-delta", "0.5")
                                .addOption("--progress-template", TransferProgress.DOWNLOAD_TEMPLATE)
                                .addOption("--progress-template", TransferProgress.POSTPROCESS_TEMPLATE)
                                .addOption("--concurrent-fragments", 3)
                                .addOption("--fragment-retries", 3)
                        }
                        if (selected == Quality.AUDIO) {
                            req.addOption("-x").addOption("--audio-format", "mp3").addOption("--audio-quality", "0")
                        } else {
                            val cap = if (selected.code > 0) "[height<=${selected.code}]" else ""
                            val format = "bv*${cap}[ext=mp4]+ba[ext=m4a]/b${cap}[ext=mp4]/bv*${cap}+ba/b${cap}"
                            req.addOption("-f", format).addOption("--merge-output-format", "mp4/mkv")
                        }
                        processId = jobId
                        if (cancelled.get()) break
                        YoutubeDL.execute(req, jobId, redirectErrorStream = false) { percentage, _, line ->
                            if (tracker != null) {
                                tracker.accept(line, SystemClock.elapsedRealtime())?.let { state ->
                                    onMain { youtubeProgress = state; progress = state.overall }
                                }
                            } else if (percentage.isFinite() && percentage >= 0f) {
                                onMain { progress = (percentage / 100f).coerceIn(0f, 1f) }
                            }
                        }
                        if (cancelled.get()) break
                        val media = workDir.listFiles().orEmpty().filter { it.isFile && it.length() > 0 && mimeFor(it.extension) != null }
                        if (media.isEmpty()) throw IllegalStateException("No completed media file")
                        val result = media.maxByOrNull { it.length() } ?: error("No media")
                        tracker?.saving(0, result.length(), SystemClock.elapsedRealtime())?.let { state ->
                            onMain { youtubeProgress = state; progress = state.overall }
                        }
                        val saved = save(result, mimeFor(result.extension)!!) { written, length ->
                            tracker?.saving(written, length, SystemClock.elapsedRealtime())?.let { state ->
                                onMain { youtubeProgress = state; progress = state.overall }
                            }
                        }
                        val completedState = tracker?.complete(SystemClock.elapsedRealtime())
                        successes++
                        onMain {
                            history = listOf(saved) + history
                            persistHistory()
                            progress = 1f
                            youtubeProgress = completedState
                        }
                    } catch (e: Exception) {
                        if (!cancelled.get()) errors.add("${position + 1}: ${errorMessage(e)}")
                    } finally {
                        processId = null
                        workDir.deleteRecursively()
                    }
                }
            } catch (e: Exception) {
                errors.add(errorMessage(e))
            } finally {
                onMain {
                    busy = ""
                    resolvingPlaylists = false
                    notice = when {
                        cancelled.get() -> "cancelled"
                        successes > 0 && successes == expanded.size && errors.isEmpty() -> "complete"
                        successes > 0 -> "partial"
                        else -> "error"
                    }
                    detail = errors.joinToString("\n").take(4000)
                    if (successes > 0 && successes == expanded.size && errors.isEmpty()) progress = 1f
                }
            }
        }
    }

    fun cancel() {
        if (busy != "download") return
        cancelled.set(true)
        val id = processId ?: return
        Thread {
            try { YoutubeDL.destroyProcessById(id) } catch (_: Exception) {}
        }.start()
    }

    private fun save(file: File, mime: String, onProgress: (Long, Long) -> Unit): Downloaded {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/VideoDownloaderPro")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Android could not create the download")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input ->
                    val buffer = ByteArray(128 * 1024)
                    val length = file.length()
                    var written = 0L
                    var lastEvent = 0L
                    while (true) {
                        if (cancelled.get()) throw InterruptedException("Cancelled")
                        val count = input.read(buffer)
                        if (count < 0) break
                        out.write(buffer, 0, count)
                        written += count
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastEvent >= 250L || written == length) {
                            onProgress(written, length)
                            lastEvent = now
                        }
                    }
                    out.flush()
                }
            } ?: throw IllegalStateException("Android could not write the download")
            if (cancelled.get()) throw InterruptedException("Cancelled")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            return Downloaded(uri.toString(), file.name, mime, file.length(), System.currentTimeMillis())
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    private fun mimeFor(extension: String): String? = when (extension.lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "opus", "ogg" -> "audio/ogg"
        "wav" -> "audio/wav"
        "aac" -> "audio/aac"
        else -> null
    }

    fun remove(item: Downloaded, deleteFile: Boolean) {
        if (deleteFile) {
            try { context.contentResolver.delete(Uri.parse(item.uri), null, null) }
            catch (e: Exception) { notice = "error"; detail = errorMessage(e); return }
        }
        history = history.filterNot { it.uri == item.uri }
        persistHistory()
    }

    private fun readHistory(): List<Downloaded> {
        return try {
            val array = JSONArray(prefs.getString("history", "[]"))
            (0 until array.length()).map {
                val o = array.getJSONObject(it)
                Downloaded(o.getString("uri"), o.getString("name"), o.getString("mime"), o.getLong("bytes"), o.getLong("time"))
            }
        } catch (_: Exception) { emptyList() }
    }

    private fun persistHistory() {
        val array = JSONArray()
        history.forEach {
            array.put(JSONObject().put("uri", it.uri).put("name", it.name).put("mime", it.mime)
                .put("bytes", it.bytes).put("time", it.timestamp))
        }
        prefs.edit().putString("history", array.toString()).apply()
    }

    private fun errorMessage(e: Exception): String =
        EngineDiagnostics.format(e.message ?: e.javaClass.simpleName)

    override fun onCleared() {
        cancelled.set(true)
        processId?.let { id -> Thread { try { YoutubeDL.destroyProcessById(id) } catch (_: Exception) {} }.start() }
        worker.shutdown()
        super.onCleared()
    }
}
