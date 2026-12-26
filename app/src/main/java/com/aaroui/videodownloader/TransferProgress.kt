package com.aaroui.videodownloader

enum class TransferStage { PREPARING, VIDEO, AUDIO, MEDIA, RETRYING, MERGING, CONVERTING, PROCESSING, SAVING, COMPLETE }

data class TransferSnapshot(
    val overall: Float = 0f,
    val known: Boolean = false,
    val stage: TransferStage = TransferStage.PREPARING,
    val part: Int = 0,
    val parts: Int = 0,
    val speedBytes: Double? = null,
    val etaSeconds: Long? = null,
    val lastActivityMs: Long = 0L
)

/**
 * One tracker per YouTube job. yt-dlp reports progress for individual formats;
 * roll those into a monotonic, explicitly approximate per-item estimate.
 * Only the successful MediaStore commit may mark the item 100%.
 */
class TransferProgress(private val audioOnly: Boolean, nowMs: Long) {
    companion object {
        // Tab-separated fields; JSON escaping protects tabs in filenames.
        const val DOWNLOAD_TEMPLATE = "download:VDP_DL\t%(progress.status)s\t%(progress.downloaded_bytes)s\t%(progress.total_bytes)s\t%(progress.total_bytes_estimate)s\t%(progress._percent)s\t%(info.vcodec)s\t%(info.acodec)s\t%(info.format_id)s\t%(progress.filename)j\t%(progress.speed)s\t%(progress.eta)s"
        const val POSTPROCESS_TEMPLATE = "postprocess:VDP_PP\t%(progress.status)s\t%(progress.postprocessor)s"
        private val formatLine = Regex("Downloading\\s+\\d+\\s+format\\(s\\):\\s*(.+)", RegexOption.IGNORE_CASE)
        private val ansi = Regex("\\u001B\\[[0-9;]*[A-Za-z]")
        private val fragmentSuffix = Regex("(?:\\.part)?(?:-Frag\\d+)?(?:\\.part)?$")
    }

    private val fractions = linkedMapOf<String, Double>()
    private var plannedParts: Int? = null
    private var currentKey: String? = null
    var snapshot = TransferSnapshot(lastActivityMs = nowMs)
        private set

    private fun publish(next: TransferSnapshot): TransferSnapshot {
        snapshot = next.copy(overall = maxOf(snapshot.overall, next.overall.coerceIn(0f, 1f)))
        return snapshot
    }

    private fun parts(): Int = maxOf(plannedParts ?: if (audioOnly) 1 else 2, fractions.size, 1)

    fun accept(raw: String, nowMs: Long): TransferSnapshot? {
        val line = ansi.replace(raw, "").trimEnd('\r', '\n')
        if (line.startsWith("[info]")) {
            val formats = formatLine.find(line)?.groupValues?.getOrNull(1)?.trim()
            if (!formats.isNullOrBlank()) {
                // yt-dlp prints the selected combination, e.g. 137+140 or 18.
                val count = formats.split(',', '+').count { it.isNotBlank() }
                if (count in 1..8) plannedParts = count
            }
        }

        if (line.startsWith("VDP_DL\t")) {
            val fields = line.split('\t')
            if (fields.size < 12) return null
            val status = fields[1]
            val downloaded = fields[2].number()
            val total = fields[3].number()?.takeIf { it > 0 }
                ?: fields[4].number()?.takeIf { it > 0 }
            val reportedPercent = fields[5].number()
            val vcodec = fields[6].lowercase()
            val acodec = fields[7].lowercase()
            val formatId = fields[8].takeUnless { it.isBlank() || it == "NA" }
            val filename = fields[9].trim('"').replace(fragmentSuffix, "")
            val key = if (formatId != null && '+' !in formatId) formatId else filename.ifBlank { formatId ?: currentKey ?: "media" }
            currentKey = key
            val fraction = when {
                status == "finished" -> 1.0
                downloaded != null && total != null -> downloaded / total
                reportedPercent != null -> reportedPercent / 100.0
                else -> null
            }?.coerceIn(0.0, 1.0)
            val prior = fractions[key] ?: 0.0
            fractions[key] = maxOf(prior, if (status == "finished") 1.0 else (fraction ?: 0.0).coerceAtMost(.995))
            val count = parts()
            val estimated = (fractions.values.sum() / count * .94).toFloat().coerceAtMost(.94f)
            val stage = when {
                audioOnly || vcodec == "none" -> TransferStage.AUDIO
                acodec == "none" -> TransferStage.VIDEO
                else -> TransferStage.MEDIA
            }
            return publish(TransferSnapshot(
                overall = estimated,
                known = fraction != null,
                stage = stage,
                part = fractions.keys.indexOf(key) + 1,
                parts = count,
                speedBytes = if(status == "finished") null else fields[10].number()?.takeIf { it > 0 },
                etaSeconds = if(status == "finished") null else fields[11].number()?.toLong()?.takeIf { it >= 0 },
                lastActivityMs = nowMs
            ))
        }

        if (line.startsWith("VDP_PP\t")) {
            val fields = line.split('\t')
            val processor = fields.getOrNull(2).orEmpty().lowercase()
            val stage = when {
                "merg" in processor -> TransferStage.MERGING
                "extractaudio" in processor || "convert" in processor -> TransferStage.CONVERTING
                else -> TransferStage.PROCESSING
            }
            // Some pre-download hooks use the postprocess template too. Do not jump
            // to the final phase until the stream has actually completed.
            val afterDownload = stage == TransferStage.MERGING || stage == TransferStage.CONVERTING ||
                (fractions.isNotEmpty() && fractions.values.all { it >= .995 })
            if (!afterDownload) return null
            return publish(snapshot.copy(overall = .94f, known = false, stage = stage,
                speedBytes = null, etaSeconds = null, lastActivityMs = nowMs))
        }

        // Fallback for engines or downloaders that also print ordinary status lines.
        if (line.startsWith("[Merger]"))
            return publish(snapshot.copy(overall = .94f, known = false, stage = TransferStage.MERGING,
                speedBytes = null, etaSeconds = null, lastActivityMs = nowMs))
        if (line.startsWith("[ExtractAudio]"))
            return publish(snapshot.copy(overall = .94f, known = false, stage = TransferStage.CONVERTING,
                speedBytes = null, etaSeconds = null, lastActivityMs = nowMs))
        if (line.startsWith("[download]") && ("retry" in line.lowercase() || "resuming" in line.lowercase()))
            return publish(snapshot.copy(stage = TransferStage.RETRYING, speedBytes = null, etaSeconds = null, lastActivityMs = nowMs))

        return null
    }

    fun saving(written: Long, total: Long, nowMs: Long): TransferSnapshot {
        val fraction = if (total > 0) (written.toDouble() / total).coerceIn(0.0, 1.0) else 0.0
        return publish(snapshot.copy(overall = (.96 + .035 * fraction).toFloat(), known = true,
            stage = TransferStage.SAVING, speedBytes = null, etaSeconds = null, lastActivityMs = nowMs))
    }

    fun complete(nowMs: Long): TransferSnapshot =
        publish(snapshot.copy(overall = 1f, known = true, stage = TransferStage.COMPLETE,
            speedBytes = null, etaSeconds = null, lastActivityMs = nowMs))

    private fun String.number(): Double? = toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
}
