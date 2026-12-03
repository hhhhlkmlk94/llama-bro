package com.suhel.llamabro.demo.models

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.ceil

/** Numbers as the app writes them. "GB" is 10^9 bytes, "MB" 10^6. */
object Format {
    private const val BYTES_PER_MB = 1_000_000.0
    private const val BYTES_PER_GB = 1_000_000_000.0
    private const val SECONDS_PER_MINUTE = 60

    /** F93 measured about 10 MB/s on Wi-Fi; the estimate on buttons assumes 8. */
    private const val ASSUMED_BYTES_PER_SECOND = 8 * BYTES_PER_MB

    /** From this size up, the library's storage line drops the decimal: "120 GB". */
    private const val WHOLE_GB_FROM_BYTES = 10_000_000_000L

    private const val THOUSAND = 1_000L
    private const val TEN_THOUSAND = 10_000L
    private const val MILLION = 1_000_000L

    private const val DAYS_IN_TWO_WEEKS = 14
    private const val DAYS_IN_TWO_MONTHS = 60
    private const val DAYS_PER_WEEK = 7
    private const val DAYS_PER_MONTH = 30

    /** 412, 880k, 1.2M. */
    fun downloads(count: Long): String =
        when {
            count < THOUSAND -> count.toString()
            count < TEN_THOUSAND -> tenths(count / (THOUSAND / 10)) + "k"
            count < MILLION -> (count / THOUSAND).toString() + "k"
            else -> tenths(count / (MILLION / 10)) + "M"
        }

    /** "2.7 GB". */
    fun sizeInGb(bytes: Long): String = String.format(Locale.ROOT, "%.1f GB", bytes / BYTES_PER_GB)

    /** "6.1 GB", and from 10 GB up without the decimal: "120 GB" (the storage line of the library). */
    fun storageGb(bytes: Long): String =
        if (bytes >= WHOLE_GB_FROM_BYTES) {
            String.format(Locale.ROOT, "%.0f GB", bytes / BYTES_PER_GB)
        } else {
            sizeInGb(bytes)
        }

    /** "约 3 分钟" or "不到 1 分钟". */
    fun downloadTime(bytes: Long): String {
        val seconds = bytes / ASSUMED_BYTES_PER_SECOND
        return if (seconds < SECONDS_PER_MINUTE) "不到 1 分钟" else "约 ${minutes(seconds)} 分钟"
    }

    /** "35 / 740 MB" or "0.9 / 3.4 GB". */
    fun arrived(bytesDone: Long, bytesTotal: Long): String =
        if (bytesTotal < BYTES_PER_GB) {
            "${(bytesDone / BYTES_PER_MB).toLong()} / ${(bytesTotal / BYTES_PER_MB).toLong()} MB"
        } else {
            String.format(Locale.ROOT, "%.1f / %.1f GB", bytesDone / BYTES_PER_GB, bytesTotal / BYTES_PER_GB)
        }

    /** "剩余不到 1 分钟" or "剩余 3 分钟". */
    fun timeLeftText(etaSeconds: Long): String =
        if (etaSeconds < SECONDS_PER_MINUTE) "剩余不到 1 分钟" else "剩余 ${minutes(etaSeconds.toDouble())} 分钟"

    /** "约 40 秒" or "约 3 分钟". */
    fun timeLeft(etaSeconds: Long): String =
        if (etaSeconds < SECONDS_PER_MINUTE) {
            "约 ${etaSeconds.coerceAtLeast(1)} 秒"
        } else {
            "约 ${minutes(etaSeconds.toDouble())} 分钟"
        }

    /** "今天使用", "昨天使用", "3 天前", "2 周前", "5 个月前"; "尚未使用" when never. */
    fun usedAgo(lastUsed: Long?, now: Long, zone: ZoneId): String {
        if (lastUsed == null) return "尚未使用"
        val then = Instant.ofEpochMilli(lastUsed).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(then, today).coerceAtLeast(0)
        return when {
            days == 0L -> "今天使用"
            days == 1L -> "昨天使用"
            days < DAYS_IN_TWO_WEEKS -> "$days 天前"
            days < DAYS_IN_TWO_MONTHS -> "${days / DAYS_PER_WEEK} 周前"
            else -> "${days / DAYS_PER_MONTH} 个月前"
        }
    }

    private fun minutes(seconds: Double): Int = ceil(seconds / SECONDS_PER_MINUTE).toInt()

    /** "3.4 GB", or "310 MB" under a gigabyte. */
    fun size(bytes: Long): String =
        if (bytes >= BYTES_PER_GB) sizeInGb(bytes) else "${(bytes / BYTES_PER_MB).toLong()} MB"

    /** [tenthsOfUnit] is a count of tenths: 12 gives "1.2", 10 gives "1". */
    private fun tenths(tenthsOfUnit: Long): String =
        if (tenthsOfUnit % 10 == 0L) (tenthsOfUnit / 10).toString() else "${tenthsOfUnit / 10}.${tenthsOfUnit % 10}"
}
