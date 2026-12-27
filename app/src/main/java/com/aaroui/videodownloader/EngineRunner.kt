package com.aaroui.videodownloader

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.util.concurrent.atomic.AtomicReference

/**
 * Use the already initialized bundled Python/yt-dlp/FFmpeg runtime.
 * Unlike the stock launcher, start each subprocess in its own writable CWD.
 * All arguments are passed directly (no shell).
 */
class EngineRunner(private val context: Context) {
    private val active = AtomicReference<Process?>(null)
    private val percentPattern = Regex("\\[download]\\s+(\\d+(?:\\.\\d+)?)%")
    private val maxCapturedOutput = 32 * 1024 * 1024

    fun cancel() {
        val process = active.get() ?: return
        runCatching { process.destroy() }
        runCatching { process.inputStream.close() }
        runCatching { process.errorStream.close() }
    }

    fun execute(
        request: YoutubeDLRequest,
        directory: File,
        captureOutput: Boolean = true,
        isCancelled: () -> Boolean = { false },
        onLine: ((Float, String) -> Unit)? = null
    ): String {
        if (isCancelled()) throw InterruptedException("Cancelled")
        val native = File(context.applicationInfo.nativeLibraryDir)
        val base = File(context.noBackupFilesDir, YoutubeDL.baseName)
        val packages = File(base, "packages")
        val pythonHome = File(packages, "python/usr")
        val python = File(native, "libpython.so")
        val ffmpeg = File(native, "libffmpeg.so")
        val quickJs = File(native, "libqjs.so")
        val core = File(File(base, YoutubeDL.ytdlpDirName), YoutubeDL.ytdlpBin)

        request.addOption("--no-cache-dir")
            .addOption("--ffmpeg-location", ffmpeg.absolutePath)
        if (quickJs.isFile) request.addOption("--js-runtimes", "quickjs:${quickJs.absolutePath}")
        val builder = EngineWorkspace.configure(
            ProcessBuilder(listOf(python.absolutePath, core.absolutePath) + request.buildCommand())
                .redirectErrorStream(false), directory
        )
        builder.environment().apply {
            this["PYTHONHOME"] = pythonHome.absolutePath
            this["LD_LIBRARY_PATH"] = listOf(File(packages, "python/usr/lib"), File(packages, "ffmpeg/usr/lib"),
                File(packages, "aria2c/usr/lib")).joinToString(":") { it.absolutePath }
            this["SSL_CERT_FILE"] = File(pythonHome, "etc/tls/cert.pem").absolutePath
            this["PATH"] = listOfNotNull(System.getenv("PATH"), native.absolutePath).joinToString(":")
        }
        val process = builder.start()
        active.set(process)
        val stdout = StringBuilder()
        val stderr = StringBuilder()
        var tooLarge = false
        val errReader = Thread {
            try {
                process.errorStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { appendTail(stderr, it, 64 * 1024) }
                }
            } catch (_: Exception) { /* stream may be closed by cancellation */ }
        }.apply { isDaemon = true; start() }

        try {
            if (isCancelled()) { cancel(); throw InterruptedException("Cancelled") }
            process.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach { line ->
                    if (isCancelled()) { cancel(); throw InterruptedException("Cancelled") }
                    if (captureOutput) {
                        if (stdout.length + line.length + 1 <= maxCapturedOutput) stdout.append(line).append('\n')
                        else tooLarge = true
                    } else {
                        appendTail(stdout, line, 8192)
                    }
                    val percent = percentPattern.find(line)?.groupValues?.get(1)?.toFloatOrNull() ?: -1f
                    onLine?.invoke(percent, line)
                }
            }
            val code = process.waitFor()
            errReader.join()
            if (isCancelled()) throw InterruptedException("Cancelled")
            if (tooLarge) throw IllegalStateException("Engine response exceeds the supported size")
            if (code != 0) throw IllegalStateException(stderr.toString().ifBlank {
                stdout.toString().takeLast(8192).ifBlank { "Download engine exited with code $code" }
            })
            return stdout.toString()
        } finally {
            runCatching { process.destroy() }
            runCatching { process.inputStream.close() }
            runCatching { process.errorStream.close() }
            active.compareAndSet(process, null)
            runCatching { errReader.join(1000) }
        }
    }

    private fun appendTail(buffer: StringBuilder, line: String, limit: Int) {
        buffer.append(line.takeLast(limit)).append('\n')
        if (buffer.length > limit) buffer.delete(0, buffer.length - limit)
    }
}
