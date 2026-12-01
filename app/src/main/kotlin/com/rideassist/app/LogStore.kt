package com.rideassist.app

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LogEntry(
    val timeMs: Long,
    val app: String,
    val fare: Double?,
    val pickupKm: Double?,
    val tripKm: Double?,
    val rating: Double?,
    /** ACCEPTED, WOULD_ACCEPT, SKIPPED, TAP_FAILED */
    val result: String,
    val rule: String,
    val detail: String,
)

/** Tab-separated log in app-private storage, capped so it cannot grow without bound. */
class LogStore(private val context: Context) {
    private val file get() = File(context.filesDir, "offers.log")

    @Synchronized
    fun append(e: LogEntry) {
        val line = listOf(
            e.timeMs, e.app, e.fare ?: "", e.pickupKm ?: "", e.tripKm ?: "", e.rating ?: "",
            e.result, e.rule, e.detail.replace('\t', ' ').replace('\n', ' '),
        ).joinToString("\t")
        file.appendText(line + "\n")
        val lines = file.readLines()
        if (lines.size > MAX_LINES) file.writeText(lines.takeLast(MAX_LINES).joinToString("\n") + "\n")
    }

    @Synchronized
    fun readAll(): List<LogEntry> {
        if (!file.exists()) return emptyList()
        return file.readLines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size < 9) return@mapNotNull null
            LogEntry(
                p[0].toLongOrNull() ?: return@mapNotNull null, p[1],
                p[2].toDoubleOrNull(), p[3].toDoubleOrNull(), p[4].toDoubleOrNull(), p[5].toDoubleOrNull(),
                p[6], p[7], p[8],
            )
        }
    }

    @Synchronized
    fun clear() {
        file.delete()
    }

    fun toCsv(entries: List<LogEntry>): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        val sb = StringBuilder("time,app,fare,pickup_km,trip_km,rating,result,rule,detail\n")
        for (e in entries) {
            sb.append(
                listOf(
                    fmt.format(Date(e.timeMs)), e.app, e.fare ?: "", e.pickupKm ?: "", e.tripKm ?: "",
                    e.rating ?: "", e.result, e.rule, q(e.detail),
                ).joinToString(","),
            ).append('\n')
        }
        return sb.toString()
    }

    companion object {
        private const val MAX_LINES = 2000
    }
}
