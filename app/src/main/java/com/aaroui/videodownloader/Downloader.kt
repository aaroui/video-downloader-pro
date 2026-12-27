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
import android.webkit.CookieManager
import android.webkit.URLUtil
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
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class Preview(val title: String, val uploader: String, val thumbnail: String?, val duration: Int, val platform: String, val playlistCount: Int? = null, val unavailable: Int = 0)
data class Downloaded(val uri: String, val name: String, val mime: String, val bytes: Long, val timestamp: Long)
enum class Quality(val code: Int) { BEST(0), HD(1080), SD(720), LOW(480), AUDIO(-1), FAST(720) }

class Downloader(app: Application) : AndroidViewModel(app) {
    private val context = app.applicationContext
    private val prefs = context.getSharedPreferences("video_downloader", Context.MODE_PRIVATE)
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val cancelled = AtomicBoolean(false)
    private val engine = EngineRunner(context)
    @Volatile private var officialConnection: HttpURLConnection? = null
    private var initialized = false
    private val sessionDirectory = File(context.cacheDir, "meta-auth")
    init { sessionDirectory.deleteRecursively() }

    var input by mutableStateOf("")
    var language by mutableStateOf(prefs.getString("lang", "fr") ?: "fr")
        private set
    var appearance by mutableStateOf(prefs.getString("appearance", "system") ?: "system")
        private set
    var approved by mutableStateOf(false)
    var useMetaSession by mutableStateOf(false)
        private set
    fun setMetaSession(value: Boolean) { useMetaSession = value; preview = null; notice = ""; detail = "" }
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
        useMetaSession = false
        if (quality == Quality.FAST && Links.extract(input).none { Links.platform(it) == "YouTube" }) quality = Quality.SD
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
        val request = YoutubeDLRequest(emptyList<String>()).addOption("--ignore-config").addOption("--version")
        val response = withEngineWorkspace { directory -> engine.execute(request, directory) }
        return response.lineSequence().map { it.trim() }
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

    private fun <T> withEngineWorkspace(block: (File) -> T): T {
        val directory = File(context.cacheDir, "engine-${UUID.randomUUID()}")
        try { return block(directory) }
        finally { directory.deleteRecursively() }
    }

    private fun loadPlaylist(url: String): PlaylistInfo {
        // YouTube mixes are dynamic rather than a fixed list of videos.
        if (Links.youtubePlaylistId(url)?.startsWith("RD") == true)
            throw IllegalArgumentException("YouTube Mix is not a fixed playlist. Use a saved playlist instead.")
        val req = baseRequest(url)
            .addOption("--yes-playlist")
            .addOption("--flat-playlist")
            .addOption("--skip-download")
            .addOption("--dump-single-json")
        return withEngineWorkspace { directory ->
            PlaylistParser.parse(engine.execute(req, directory, isCancelled = cancelled::get))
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
                    val raw = withEngineWorkspace { directory ->
                        engine.execute(request(url).addOption("--dump-json"), directory, isCancelled = cancelled::get)
                    }
                    val json = raw.lineSequence().lastOrNull { it.trimStart().startsWith("{") } ?: raw
                    val info = JSONObject(json)
                    val platform = Links.platform(url).orEmpty()
                    fun field(name: String): String? = info.optString(name).takeIf { it.isNotBlank() && it != "null" }
                    Preview(field("title") ?: platform, field("uploader").orEmpty(),
                        field("thumbnail")?.takeIf { it.startsWith("https://") }, info.optDouble("duration", 0.0).toInt(), platform)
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
        val useSessionForJob = useMetaSession
        useMetaSession = false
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
                    val authenticated = useSessionForJob && MetaSession.isMetaLink(url)
                    var sessionFile: File? = null
                    try {
                        if (!workDir.mkdirs()) throw IllegalStateException("Unable to create temporary folder")
                        val tracker = if (Links.platform(url) == "YouTube") TransferProgress(selected == Quality.AUDIO, SystemClock.elapsedRealtime()) else null
                        val initialState = tracker?.snapshot
                        onMain { index = position + 1; progress = 0f; youtubeProgress = initialState }
                        val effectiveUrl = if (authenticated) MetaSession.target(url)
                            ?: throw SessionUnavailable("link") else url
                        val req = request(effectiveUrl)
                            .addOption("--newline")
                            .addOption("--no-mtime")
                            .addOption("--no-overwrites")
                            .addOption("--windows-filenames")
                            .addOption("--paths", "home:${workDir.absolutePath}")
                            .addOption("--paths", "temp:${EngineWorkspace.temp(workDir).absolutePath}")
                            .addOption("-o", "%(title).120B.%(ext)s")
                        if (authenticated) {
                            val host = MetaSession.host(effectiveUrl) ?: throw SessionUnavailable("link")
                            val cookies = CookieManager.getInstance()
                            val jar = MetaSession.cookieJar(effectiveUrl, cookies.getCookie("https://$host/"),
                                cookies.getCookie(effectiveUrl)) ?: throw SessionUnavailable("login")
                            if (!sessionDirectory.isDirectory && !sessionDirectory.mkdirs()) throw SessionUnavailable("file")
                            val file = File.createTempFile("session-", ".txt", sessionDirectory)
                            sessionFile = file
                            file.writeText(jar)
                            req.addOption("--cookies", file.absolutePath)
                                .addOption("--no-cache-dir")
                        }
                        if (tracker != null) {
                            req.addOption("--progress")
                                .addOption("--progress-delta", "0.5")
                                .addOption("--progress-template", TransferProgress.DOWNLOAD_TEMPLATE)
                                .addOption("--progress-template", TransferProgress.POSTPROCESS_TEMPLATE)
                                .addOption("--concurrent-fragments", DownloadProfile.YOUTUBE_FRAGMENTS)
                                .addOption("--buffer-size", "256K")
                                .addOption("--fragment-retries", 3)
                        }
                        if (selected == Quality.AUDIO) {
                            req.addOption("-f", DownloadProfile.AUDIO_FORMAT)
                            req.addOption("-x").addOption("--audio-format", "mp3").addOption("--audio-quality", "0")
                        } else {
                            req.addOption("-f", DownloadProfile.videoFormat(selected, tracker != null))
                                .addOption("--merge-output-format", "mp4/mkv")
                            DownloadProfile.formatSort(selected, tracker != null)?.let { req.addOption("-S", it) }
                        }
                        if (cancelled.get()) break
                        engine.execute(req, workDir, captureOutput = false, isCancelled = cancelled::get) { percentage, line ->
                            if (tracker != null) {
                                tracker.accept(line, SystemClock.elapsedRealtime())?.let { state ->
                                    onMain { youtubeProgress = state; progress = state.overall }
                                }
                            } else if (percentage.isFinite() && percentage >= 0f) {
                                onMain { progress = maxOf(progress, (percentage / 100f).coerceIn(0f, .99f)) }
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
                        if (!cancelled.get()) {
                            // Never include raw extractor errors or signed URLs for authenticated jobs.
                            val reason = if (authenticated) sessionError(e) else errorMessage(e)
                            errors.add("${position + 1}: $reason")
                        }
                    } finally {
                        sessionFile?.delete()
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

    /**
     * Called only after a user confirms an explicit official WebView download event.
     * Cookies are read for each verified HTTPS destination, never exported or logged.
     */
    fun downloadOfficialVideo(url: String, disposition: String?, mimeHint: String?, userAgent: String?) {
        if (busy.isNotEmpty() || !OfficialMedia.isTrustedDownload(url)) return
        cancelled.set(false)
        busy = "download"
        notice = ""
        detail = ""
        progress = 0f
        total = 1
        index = 1
        resolvingPlaylists = false
        youtubeProgress = TransferSnapshot(lastActivityMs = SystemClock.elapsedRealtime())
        worker.execute {
            val dir = File(context.cacheDir, "official-${UUID.randomUUID()}")
            try {
                if (!dir.mkdirs()) throw IllegalStateException("Unable to create temporary folder")
                val result = fetchOfficialVideo(url, disposition, mimeHint, userAgent, dir)
                if (cancelled.get()) throw InterruptedException("Cancelled")
                val tracker = TransferProgress(false, SystemClock.elapsedRealtime())
                val savingState = tracker.saving(0, result.first.length(), SystemClock.elapsedRealtime())
                onMain { youtubeProgress = savingState; progress = savingState.overall }
                val saved = save(result.first, result.second) { written, length ->
                    val state = tracker.saving(written, length, SystemClock.elapsedRealtime())
                    onMain { youtubeProgress = state; progress = state.overall }
                }
                val done = tracker.complete(SystemClock.elapsedRealtime())
                onMain {
                    history = listOf(saved) + history
                    persistHistory()
                    progress = 1f
                    youtubeProgress = done
                    notice = "complete"
                }
            } catch (e: Exception) {
                onMain {
                    notice = if (cancelled.get()) "cancelled" else "error"
                    detail = if (cancelled.get()) "" else "The official video download could not be completed. Open the site and try again."
                }
            } finally {
                officialConnection?.disconnect()
                officialConnection = null
                dir.deleteRecursively()
                onMain { busy = "" }
            }
        }
    }

    private fun fetchOfficialVideo(initial: String, dispositionHint: String?, mimeHint: String?,
                                   userAgent: String?, dir: File): Pair<File, String> {
        var target = initial
        repeat(6) {
            if (cancelled.get()) throw InterruptedException("Cancelled")
            if (!OfficialMedia.isTrustedDownload(target))
                throw IllegalStateException("The official download redirected to an unsupported host")
            val connection = URL(target).openConnection() as HttpURLConnection
            officialConnection = connection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 20000
                connection.readTimeout = 25000
                connection.requestMethod = "GET"
                connection.setRequestProperty("Accept", "video/*,application/octet-stream")
                connection.setRequestProperty("Accept-Encoding", "identity")
                if (!userAgent.isNullOrBlank()) connection.setRequestProperty("User-Agent", userAgent)
                // CookieManager scopes cookies to this exact URL; do not reuse the
                // header across redirects and never pass it to the public engine.
                CookieManager.getInstance().getCookie(target)?.takeIf { it.isNotBlank() }?.let { cookie ->
                    connection.setRequestProperty("Cookie", cookie)
                }
                val status = connection.responseCode
                if (status in listOf(301, 302, 303, 307, 308)) {
                    val location = connection.getHeaderField("Location")
                        ?: throw IllegalStateException("Missing redirect location")
                    target = URL(URL(target), location).toString()
                    return@repeat
                }
                if (status != 200) throw IllegalStateException("Official download unavailable (HTTP $status)")
                val mime = connection.contentType?.substringBefore(';')?.trim()
                val name = OfficialMedia.cleanName(URLUtil.guessFileName(target,
                    connection.getHeaderField("Content-Disposition") ?: dispositionHint, mime ?: mimeHint))
                if (!OfficialMedia.isVideoResponse(mime, name))
                    throw IllegalStateException("The website did not provide a downloadable video file")
                val resolvedMime = mime?.takeIf { it.startsWith("video/", true) }
                    ?: mimeFor(name.substringAfterLast('.', ""))?.takeIf { it.startsWith("video/") }
                    ?: "video/mp4"
                val file = File(dir, name)
                val length = connection.contentLengthLong
                var read = 0L
                var last = 0L
                val started = SystemClock.elapsedRealtime()
                connection.inputStream.use { input ->
                    file.outputStream().use { out ->
                        val buffer = ByteArray(128 * 1024)
                        while (true) {
                            if (cancelled.get()) throw InterruptedException("Cancelled")
                            val count = input.read(buffer)
                            if (count < 0) break
                            out.write(buffer, 0, count)
                            read += count
                            val now = SystemClock.elapsedRealtime()
                            if (now - last >= 500L) {
                                val fraction = if (length > 0) ((read.toDouble() / length) * .94).toFloat().coerceIn(0f, .94f) else 0f
                                val rate = read * 1000.0 / (now - started).coerceAtLeast(1)
                                val state = TransferSnapshot(overall = fraction, known = length > 0,
                                    stage = TransferStage.MEDIA, part = 1, parts = 1,
                                    speedBytes = rate.takeIf { it > 0 }, lastActivityMs = now)
                                onMain { youtubeProgress = state; progress = state.overall }
                                last = now
                            }
                        }
                    }
                }
                if (read <= 0 || (length > 0 && read != length))
                    throw IllegalStateException("Incomplete official video download")
                return file to resolvedMime
            } finally {
                connection.disconnect()
                officialConnection = null
            }
        }
        throw IllegalStateException("Too many download redirects")
    }

    fun cancel() {
        if (busy != "download") return
        cancelled.set(true)
        val connection = officialConnection
        Thread {
            try { connection?.disconnect() } catch (_: Exception) {}
            engine.cancel()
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

    private class SessionUnavailable(val reason: String) : Exception()
    private fun sessionError(e: Exception): String {
        val reason = (e as? SessionUnavailable)?.reason
        return when (language) {
            "ar" -> when (reason) {
                "link" -> "استعمل رابط المنشور أو الفيديو المباشر من الموقع الرسمي."
                "login" -> "لا توجد جلسة دخول محلية لهذا الموقع. سجّل الدخول من قسم الحسابات."
                else -> "التنزيل باستخدام الجلسة غير متاح. تحقق من صلاحية الحساب وإذن التنزيل."
            }
            "en" -> when (reason) {
                "link" -> "Use the direct post or video link from the official site."
                "login" -> "No local sign-in session found. Sign in from Accounts first."
                else -> "Session download unavailable. Check the account and download permission."
            }
            else -> when (reason) {
                "link" -> "Utilisez le lien direct de la publication ou de la vidéo du site officiel."
                "login" -> "Aucune session locale. Connectez-vous dans Comptes."
                else -> "Téléchargement avec session indisponible. Vérifiez le compte et l’autorisation."
            }
        }
    }

    private fun errorMessage(e: Exception): String =
        EngineDiagnostics.format(e.message ?: e.javaClass.simpleName)

    override fun onCleared() {
        cancelled.set(true)
        officialConnection?.let { connection -> Thread { try { connection.disconnect() } catch (_: Exception) {} }.start() }
        Thread { engine.cancel() }.start()
        worker.shutdown()
        super.onCleared()
    }
}
