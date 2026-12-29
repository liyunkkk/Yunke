package io.github.mangi.eta.data.mind

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MindSourceCollectorTest {
    private fun notif(
        pkg: String = "com.example.chat",
        title: String = "标题",
        text: String = "正文",
        at: Long = 1_000L,
    ) = MindSourceCollector.RawNotification(pkg, title, text, at)

    @Test
    fun otpRequiresKeywordAndDigits() {
        assertTrue(MindSourceCollector.isOtp("银行", "您的验证码是 123456"))
        assertTrue(MindSourceCollector.isOtp("动态口令", "123456 请勿泄露"))
        assertFalse(MindSourceCollector.isOtp("快递", "取件码 123456"))
        assertFalse(MindSourceCollector.isOtp("验证码", "请在应用内查看"))
    }

    @Test
    fun excludedAndNoiseFiltered() {
        val signals = MindSourceCollector.filterAndFoldNotifications(
            raw = listOf(
                notif(pkg = "com.eg.android.AlipayGphone", text = "到账 100 元"),
                notif(pkg = "com.example.dl", title = "下载", text = "45%"),
                notif(text = "会议改到三点"),
            ),
            excludedPackages = MindSourceCollector.DEFAULT_EXCLUDED_PACKAGES,
        )
        assertEquals(1, signals.size)
        assertTrue(signals.single().contains("会议改到三点"))
    }

    @Test
    fun burstFoldsWithinTenMinutes() {
        val base = 1_000_000L
        val signals = MindSourceCollector.filterAndFoldNotifications(
            raw = (0 until 5).map { notif(text = "消息$it", at = base + it * 60_000L) } +
                notif(text = "很久以后", at = base + 60 * 60_000L),
            excludedPackages = emptySet(),
        )
        assertEquals(2, signals.size)
        assertTrue(signals.first().contains("另有 3 条已折叠"))
    }

    @Test
    fun notificationSignalCapAndCharClamp() {
        val signals = MindSourceCollector.filterAndFoldNotifications(
            raw = (0 until 30).map {
                notif(pkg = "com.example.$it", text = "x".repeat(500), at = it * 3_600_000L)
            },
            excludedPackages = emptySet(),
        )
        assertTrue(signals.size <= MindSourceCollector.MAX_NOTIFICATION_SIGNALS)
        assertTrue(signals.sumOf { it.length } <= MindSourceCollector.MAX_NOTIFICATION_CHARS)
    }

    @Test
    fun calendarDigestStableAndSensitive() {
        val events = listOf(
            MindSourceCollector.CalendarEvent(100L, 200L, "评审", false),
        )
        assertEquals(
            MindSourceCollector.calendarDigest(events),
            MindSourceCollector.calendarDigest(events),
        )
        assertFalse(
            MindSourceCollector.calendarDigest(events) ==
                MindSourceCollector.calendarDigest(
                    listOf(MindSourceCollector.CalendarEvent(100L, 200L, "改期", false)),
                ),
        )
    }

    @Test
    fun notificationSinceClamps() {
        val now = 100L * 24 * 60 * 60 * 1_000L
        assertEquals(now - MindSourceCollector.FIRST_LOOKBACK_MS,
            MindSourceCollector.notificationSinceMs(null, now))
        assertEquals(now - MindSourceCollector.MAX_LOOKBACK_MS,
            MindSourceCollector.notificationSinceMs(0L, now))
        assertEquals(now - 1_000L,
            MindSourceCollector.notificationSinceMs(now - 1_000L, now))
    }

    @Test
    fun defaultExcludedContainsFinance() {
        assertTrue("com.eg.android.AlipayGphone" in MindSourceCollector.DEFAULT_EXCLUDED_PACKAGES)
        assertTrue("com.unionpay" in MindSourceCollector.DEFAULT_EXCLUDED_PACKAGES)
        assertEquals(
            MindSourceCollector.DEFAULT_EXCLUDED_PACKAGES,
            MindSourceCollector.parseExcludedPackages(null),
        )
    }
}
