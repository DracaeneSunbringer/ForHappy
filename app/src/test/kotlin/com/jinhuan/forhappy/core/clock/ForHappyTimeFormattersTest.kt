package com.jinhuan.forhappy.core.clock

import com.jinhuan.forhappy.core.seen.SeenTracker
import com.jinhuan.forhappy.ui.disguise.FeishuDisguiseHelpers
import com.jinhuan.forhappy.ui.me.formatMeTime
import com.jinhuan.forhappy.ui.notifications.formatRelativeNotifTime
import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class ForHappyTimeFormattersTest {
    private val sampleEpochSec = 1_735_689_599L // 2024-12-31T23:59:59Z -> 2025-01-01 07:59:59 UTC+8
    private val sampleEpochMs = sampleEpochSec * 1000L

    @Test
    fun allPatternsMatchSimpleDateFormatParityAcrossTimezones() {
        val cases =
            listOf(
                Triple("yyyy-MM-dd", Locale.CHINA, ForHappyTimeFormatters.YYYY_MM_DD_CN),
                Triple("yyyy-MM-dd", Locale.US, ForHappyTimeFormatters.YYYY_MM_DD_US),
                Triple("yyyy-MM-dd HH:mm", Locale.CHINA, ForHappyTimeFormatters.YYYY_MM_DD_HH_MM_CN),
                Triple("MM-dd HH:mm", Locale.CHINA, ForHappyTimeFormatters.MM_DD_HH_MM_CN),
                Triple("MM-dd", Locale.CHINA, ForHappyTimeFormatters.MM_DD_CN),
                Triple("HH:mm", Locale.CHINA, ForHappyTimeFormatters.HH_MM_CN),
                Triple("HH:mm", Locale.US, ForHappyTimeFormatters.HH_MM_US),
                Triple("HH:mm:ss", Locale.CHINA, ForHappyTimeFormatters.HH_MM_SS_CN),
                Triple("'昨天' HH:mm", Locale.CHINA, ForHappyTimeFormatters.YESTERDAY_HH_MM_CN),
                Triple("M月d日 HH:mm", Locale.CHINA, ForHappyTimeFormatters.M_MONTH_D_DAY_HH_MM_CN),
                Triple("yyyy年M月d日 HH:mm", Locale.CHINA, ForHappyTimeFormatters.YYYY_YEAR_M_MONTH_D_DAY_HH_MM_CN),
            )

        val zonePairs =
            listOf(
                "Asia/Shanghai" to ForHappyTimeFormatters.SHANGHAI_ZONE,
                "GMT+08:00" to ForHappyTimeFormatters.UTC_PLUS_8,
                "UTC" to ZoneId.of("UTC"),
                "America/Los_Angeles" to ZoneId.of("America/Los_Angeles"),
            )

        for ((tzId, zoneId) in zonePairs) {
            for ((pattern, locale, formatter) in cases) {
                val expected =
                    SimpleDateFormat(pattern, locale)
                        .apply {
                            timeZone = TimeZone.getTimeZone(tzId)
                        }.format(Date(sampleEpochMs))

                assertEquals(
                    "epochSec parity failed for pattern=$pattern tz=$tzId",
                    expected,
                    ForHappyTimeFormatters.formatEpochSec(sampleEpochSec, formatter, zoneId),
                )
                assertEquals(
                    "epochMillis parity failed for pattern=$pattern tz=$tzId",
                    expected,
                    ForHappyTimeFormatters.formatEpochMillis(sampleEpochMs, formatter, zoneId),
                )
            }
        }
    }

    @Test
    fun systemZoneReflectsDefaultTimezoneChanges() {
        val original = TimeZone.getDefault()
        try {
            for (tzId in listOf("UTC", "Asia/Tokyo", "America/New_York")) {
                TimeZone.setDefault(TimeZone.getTimeZone(tzId))
                val expected = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(sampleEpochMs))
                assertEquals(
                    expected,
                    ForHappyTimeFormatters.formatEpochSec(
                        epochSec = sampleEpochSec,
                        formatter = ForHappyTimeFormatters.MM_DD_HH_MM_CN,
                        zone = ForHappyTimeFormatters.systemZone(),
                    ),
                )
                assertEquals(expected, formatMeTime(sampleEpochSec))
            }
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test
    fun nonPositiveGuardsReturnEmptyString() {
        assertEquals(
            "",
            ForHappyTimeFormatters.formatPositiveEpochSec(
                0L,
                ForHappyTimeFormatters.MM_DD_HH_MM_CN,
                ForHappyTimeFormatters.SHANGHAI_ZONE,
            ),
        )
        assertEquals(
            "",
            ForHappyTimeFormatters.formatPositiveEpochSec(
                -100L,
                ForHappyTimeFormatters.YYYY_MM_DD_HH_MM_CN,
                ForHappyTimeFormatters.UTC_PLUS_8,
            ),
        )
        assertEquals(
            "",
            ForHappyTimeFormatters.formatPositiveEpochMillis(
                0L,
                ForHappyTimeFormatters.HH_MM_US,
                ForHappyTimeFormatters.UTC_PLUS_8,
            ),
        )
        assertEquals("", formatMeTime(0L))
        assertEquals("", formatMeTime(-1L))
        assertEquals("", formatRelativeNotifTime(0L))
        assertEquals("", FeishuDisguiseHelpers.formatClock(null))
        assertEquals("", FeishuDisguiseHelpers.formatClock(0L))
        assertEquals("", FeishuDisguiseHelpers.formatClock(-5L))
    }

    @Test
    fun shanghaiIsoDateMatchesInstantAtZoneLocalDate() {
        val timestamps =
            listOf(
                1_735_660_799L, // 2024-12-31 23:59:59+08:00
                1_735_660_800L, // 2025-01-01 00:00:00+08:00
                sampleEpochSec,
            )
        for (ts in timestamps) {
            val expected =
                Instant
                    .ofEpochSecond(ts)
                    .atZone(ZoneId.of("Asia/Shanghai"))
                    .toLocalDate()
                    .toString()
            assertEquals(expected, ForHappyTimeFormatters.shanghaiIsoDate(ts))
        }
    }

    @Test
    fun preservedHelperSignaturesProduceExpectedOutput() {
        assertEquals("2025-01-01", SeenTracker.dayOfUtc8(sampleEpochSec))
        assertEquals("07:59", FeishuDisguiseHelpers.formatClock(sampleEpochSec))
        assertEquals("07:59", FeishuDisguiseHelpers.formatClock(sampleEpochMs))

        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))
            val nowMs = 1_735_700_400_000L // 2025-01-01 11:00:00+08:00
            assertEquals("刚刚", formatRelativeNotifTime(nowMs / 1000L - 30L, nowMs))
            assertEquals("5 分钟前", formatRelativeNotifTime(nowMs / 1000L - 300L, nowMs))
            assertEquals("今天 07:59", formatRelativeNotifTime(sampleEpochSec, nowMs))
            assertEquals("昨天 23:59", formatRelativeNotifTime(1_735_660_799L, nowMs))
            assertEquals("2024年12月20日 08:00", formatRelativeNotifTime(1_734_652_800L, nowMs))
        } finally {
            TimeZone.setDefault(original)
        }
    }
}
