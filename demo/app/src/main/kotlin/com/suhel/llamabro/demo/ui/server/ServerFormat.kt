package com.suhel.llamabro.demo.ui.server

import com.suhel.llamabro.demo.server.LogLine
import com.suhel.llamabro.demo.server.Thermal
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One request in the page's log: what was asked ([title]), when, by whom and how much ([line]), and its [status]. */
data class LogRow(val title: String, val line: String, val status: String)

/** The Server page's words for the server's numbers: the masked key, the log, the speed and the heat. */
object ServerFormat {
    /** The key while it is hidden, in its row and in every snippet: the same length whatever the key. */
    const val MASK = "••••••••"

    fun url(address: String, port: Int) = "http://$address:$port"

    /**
     * "Mac · Chrome": a browser's user agent as the pairing question names the computer, its system and its browser;
     * null when the agent names neither. Only the common ones: anything else is left out rather than guessed.
     */
    fun device(userAgent: String?): String? {
        val agent = userAgent.orEmpty()
        val system = SYSTEMS.firstOrNull { (mark, _) -> mark in agent }?.second
        val browser = BROWSERS.firstOrNull { (mark, _) -> mark in agent }?.second
        return listOfNotNull(system, browser).joinToString(" · ").ifEmpty { null }
    }

    /** "1 / 2 忙碌": the requests being answered of the ones the model takes at once. */
    fun busy(busy: Int, slots: Int) = "$busy / $slots 忙碌"

    fun logRow(line: LogLine, zone: ZoneId, locale: Locale): LogRow {
        val time = DateTimeFormatter.ofPattern("HH:mm:ss", locale).format(Instant.ofEpochMilli(line.time).atZone(zone))
        val count = NumberFormat.getIntegerInstance(locale)
        val facts =
            if (line.method == null) {
                listOf("已拒绝")
            } else {
                listOfNotNull(
                    if (line.promptTokens != null && line.predictedTokens != null) {
                        "输入 ${count.format(line.promptTokens)} / 输出 ${count.format(line.predictedTokens)}"
                    } else {
                        null
                    },
                    line.millis?.let { seconds(it, locale) },
                )
            }
        val title = if (line.method == null) line.path else "${line.method} ${line.path}"
        return LogRow(title, (listOf(time, line.client) + facts).joinToString(" · "), line.status.toString())
    }

    fun speed(log: List<LogLine>, locale: Locale): String? = tokensPerSecond(log, locale)?.let { "$it tok/s" }

    fun tokensPerSecond(log: List<LogLine>, locale: Locale): String? =
        log.firstNotNullOfOrNull(::tokensPerSecond)?.let { String.format(locale, "%.1f", it) }

    fun slots(busy: Int, slots: Int) = "$busy / $slots"

    fun temperature(thermal: Thermal): String = TEMPERATURE.getOrElse(thermal.status) { TEMPERATURE.last() }

    fun lastRequest(line: LogLine, zone: ZoneId, locale: Locale): String {
        val row = logRow(line, zone, locale)
        return "${row.title} · ${row.status} · ${row.line.substringBefore(" · ")}"
    }

    private fun tokensPerSecond(line: LogLine): Double? {
        val tokens = line.predictedTokens ?: 0
        val millis = line.millis ?: 0L
        return if (tokens > 0 && millis > 0) tokens * MILLIS_PER_SECOND / millis else null
    }

    fun heat(thermal: Thermal): String {
        val status = STATUS.getOrElse(thermal.status) { STATUS.last() }
        val headroom = thermal.headroom?.let { "距离重度降频已达 ${(it * PERCENT).toInt()}%" }
        return listOfNotNull(status, headroom).joinToString(" · ")
    }

    private fun seconds(millis: Long, locale: Locale) = String.format(locale, "%.1f 秒", millis / MILLIS_PER_SECOND)

    private val STATUS =
        listOf(
            "未降频",
            "轻度降频",
            "中度降频",
            "重度降频",
            "严重过热",
            "温度过高：系统可能会关闭应用",
            "温度过高：手机可能会自动关机",
        )

    private val TEMPERATURE = listOf("正常", "微热", "温热", "较热", "过热", "紧急", "关机")

    // first match wins: Android's agent says Linux too, and Edge's and Opera's say Chrome
    private val SYSTEMS =
        listOf(
            "iPhone" to "iPhone",
            "iPad" to "iPad",
            "Android" to "Android",
            "CrOS" to "ChromeOS",
            "Macintosh" to "Mac",
            "Windows" to "Windows",
            "Linux" to "Linux",
        )
    private val BROWSERS =
        listOf(
            "Edg/" to "Edge",
            "OPR/" to "Opera",
            "Firefox/" to "Firefox",
            "CriOS/" to "Chrome",
            "Chrome/" to "Chrome",
            "Safari/" to "Safari",
            "curl/" to "curl",
        )

    private const val MILLIS_PER_SECOND = 1_000.0
    private const val PERCENT = 100
}
