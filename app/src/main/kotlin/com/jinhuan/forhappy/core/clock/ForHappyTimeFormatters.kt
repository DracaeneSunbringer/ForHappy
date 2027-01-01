package com.jinhuan.forhappy.core.clock

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Centralized, thread-safe [DateTimeFormatter] helpers for timestamp and date formatting.
 *
 * Callers must pass an explicit [ZoneId] (such as [SHANGHAI_ZONE], [UTC_PLUS_8], or
 * [systemZone]) so timezone behavior stays explicit at every call site.
 */
object ForHappyTimeFormatters {
    val SHANGHAI_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
    val UTC_PLUS_8: ZoneOffset = ZoneOffset.ofHours(8)

    fun systemZone(): ZoneId = ZoneId.systemDefault()

    val YYYY_MM_DD_CN: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.CHINA)
    val YYYY_MM_DD_US: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
    val YYYY_MM_DD_HH_MM_CN: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.CHINA)
    val MM_DD_HH_MM_CN: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA)
    val MM_DD_CN: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd", Locale.CHINA)
    val HH_MM_CN: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)
    val HH_MM_US: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    val HH_MM_SS_CN: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.CHINA)
    val YESTERDAY_HH_MM_CN: DateTimeFormatter = DateTimeFormatter.ofPattern("'昨天' HH:mm", Locale.CHINA)
    val M_MONTH_D_DAY_HH_MM_CN: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA)
    val YYYY_YEAR_M_MONTH_D_DAY_HH_MM_CN: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm", Locale.CHINA)

    fun formatEpochSec(
        epochSec: Long,
        formatter: DateTimeFormatter,
        zone: ZoneId,
    ): String = Instant.ofEpochSecond(epochSec).atZone(zone).format(formatter)

    fun formatPositiveEpochSec(
        epochSec: Long,
        formatter: DateTimeFormatter,
        zone: ZoneId,
    ): String = if (epochSec <= 0L) "" else formatEpochSec(epochSec, formatter, zone)

    fun formatEpochMillis(
        epochMillis: Long,
        formatter: DateTimeFormatter,
        zone: ZoneId,
    ): String = Instant.ofEpochMilli(epochMillis).atZone(zone).format(formatter)

    fun formatPositiveEpochMillis(
        epochMillis: Long,
        formatter: DateTimeFormatter,
        zone: ZoneId,
    ): String = if (epochMillis <= 0L) "" else formatEpochMillis(epochMillis, formatter, zone)

    fun shanghaiIsoDate(epochSec: Long): String =
        Instant
            .ofEpochSecond(epochSec)
            .atZone(SHANGHAI_ZONE)
            .toLocalDate()
            .toString()
}
