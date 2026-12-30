package io.github.mangi.eta.data.mind

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import io.github.mangi.eta.agent.device.AgentNotificationHistoryService
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.MindPulseWatermarkEntity
import io.github.mangi.eta.data.repository.NotificationHistoryRepository
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Mind 阶段 2b 多源信号采集：日历（T2）+ 通知（T3）。
 *
 * 口径（按 MIND-STAGE2B-EVAL 收紧版）：
 * - 源级独立开关、全部默认关、首次开启明示确认后才采集（见 Prefs）；
 * - 日历只采时间+标题+全天标记（不采地点/描述/参会人），过去 2 小时 ~
 *   未来 72 小时、最多 12 条；内容摘要水位线去重，窗口不变整源无信号；
 * - 通知只采水位线之后的新通知（首次回溯 24 小时、钳制 7 天），
 *   排除名单（预置金融类）+ OTP 剔除 + 常驻噪音剔除 + 墓碑拦截四层过滤，
 *   同应用 10 分钟突发折叠，每轮最多 10 条信号、子上限 6000 字；
 * - 水位线复用 mind_pulse_watermarks 表的特殊键行，不新增 Room 表：
 *   conversation_id = "__mind_source__:notification:global" /
 *   "__mind_source__:calendar:window72h"，last_message_id 存通知时间戳 /
 *   日历窗口 SHA-256。只在整轮写卷成功后由协调器提交，失败不丢信号；
 * - 无权限整源静默跳过，不在脉搏里弹窗索要。
 */
internal object MindSourceCollector {
    const val NOTIFICATION_WATERMARK_KEY = "__mind_source__:notification:global"
    const val CALENDAR_WATERMARK_KEY = "__mind_source__:calendar:window72h"

    const val MAX_NOTIFICATION_SIGNALS = 10
    const val MAX_NOTIFICATION_CHARS = 6_000
    const val MAX_CALENDAR_EVENTS = 12
    const val MAX_CALENDAR_CHARS = 2_000
    const val NOTIFICATION_PREVIEW_CHARS = 180
    const val BURST_WINDOW_MS = 10L * 60 * 1_000L
    const val FIRST_LOOKBACK_MS = 24L * 60 * 60 * 1_000L
    const val MAX_LOOKBACK_MS = 7L * 24 * 60 * 60 * 1_000L
    const val CALENDAR_PAST_MS = 2L * 60 * 60 * 1_000L
    const val CALENDAR_FUTURE_MS = 72L * 60 * 60 * 1_000L

    /** 通知排除名单预置：自身/系统噪音 + 国内常见银行与支付类包名。 */
    val DEFAULT_EXCLUDED_PACKAGES: Set<String> = setOf(
        "io.github.mangi.eta",
        "android",
        "com.android.systemui",
        // 支付
        "com.eg.android.AlipayGphone",
        "com.tencent.mm", // 微信含支付提醒；用户可在设置里移除后采集聊天通知
        "com.unionpay",
        "com.jingdong.app.mall",
        // 银行（常见包名，名单可在设置页增删）
        "com.icbc",
        "com.chinamworld.bocmbci",
        "com.ccb.ccbnetpay",
        "com.android.bankabc",
        "com.cmbchina.ccd.pluto.cmbActivity",
        "com.bankcomm.Bankcomm",
        "cn.com.spdb.mobilebank",
        "com.cib.cibmb",
        "com.cebbank.mobile.cemb",
        "com.pingan.bank",
        "com.yitong.mbank.psbc",
        "com.hxb.mobile.client",
        "com.cgbchina.xpt",
        "com.mbank.cmbc",
        "com.sxfy.mbank",
        "com.webank.wemoney",
        "com.mybank.android.phone",
        "com.tencent.wecard",
        "com.miui.securitycenter",
        "com.miui.packageinstaller",
    )

    internal data class RawNotification(
        val packageName: String,
        val title: String,
        val text: String,
        val postedAt: Long,
    )

    internal data class CalendarEvent(
        val beginMs: Long,
        val endMs: Long,
        val title: String,
        val allDay: Boolean,
    )

    internal data class SourceResult(
        val signals: List<MindPulseCollector.ExternalSignal> = emptyList(),
        val pendingWatermarks: List<MindPulseWatermarkEntity> = emptyList(),
    )

    // ── 纯逻辑（单测覆盖） ────────────────────────────────────────────────

    private val OTP_KEYWORDS = listOf(
        "验证码", "校验码", "动态码", "安全码", "登录码", "口令", "动态密码",
        "校验", "verification code", "passcode", "otp", "one-time",
    )
    private val OTP_DIGITS = Regex("(?<!\\d)\\d{4,8}(?!\\d)")
    private val NOISE_PATTERNS = listOf(
        Regex("^\\s*\\d{1,3}%\\s*$"),
        Regex("(?i)(正在下载|下载中|下载\\s*\\d{1,3}%|downloading|正在播放|now playing|步数|steps)"),
        Regex("^\\s*[\\d,]+\\s*(步|steps)\\s*$", RegexOption.IGNORE_CASE),
    )

    /** OTP：关键词与 4–8 位数字同时命中才剔除，避免误杀普通数字通知。 */
    fun isOtp(title: String, text: String): Boolean {
        val combined = "$title $text"
        val lower = combined.lowercase(Locale.ROOT)
        return OTP_KEYWORDS.any { it in lower } && OTP_DIGITS.containsMatchIn(combined)
    }

    fun isNoise(title: String, text: String): Boolean {
        val combined = "$title $text".trim()
        return NOISE_PATTERNS.any { it.containsMatchIn(combined) }
    }

    fun parseExcludedPackages(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return DEFAULT_EXCLUDED_PACKAGES
        return raw.split(',', '\n', ';', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun encodeExcludedPackages(packages: Set<String>): String =
        packages.sorted().joinToString("\n")

    /**
     * 通知过滤+突发折叠：同应用 10 分钟窗口连发折成一条，
     * 保留最多 2 条原文预览（各截 [NOTIFICATION_PREVIEW_CHARS] 字）。
     */
    fun filterAndFoldNotifications(
        raw: List<RawNotification>,
        excludedPackages: Set<String>,
        suppressed: (String) -> Boolean = { false },
    ): List<String> {
        val kept = raw
            .filter { it.packageName !in excludedPackages }
            .filterNot { isOtp(it.title, it.text) }
            .filterNot { isNoise(it.title, it.text) }
            .filterNot { suppressed("${it.title} ${it.text}") }
            .sortedBy { it.postedAt }
        val folded = mutableListOf<String>()
        var index = 0
        while (index < kept.size && folded.size < MAX_NOTIFICATION_SIGNALS) {
            val first = kept[index]
            val group = mutableListOf(first)
            var next = index + 1
            while (next < kept.size &&
                kept[next].packageName == first.packageName &&
                kept[next].postedAt - group.last().postedAt <= BURST_WINDOW_MS
            ) {
                group += kept[next]
                next++
            }
            val previews = group.take(2).map { item ->
                listOf(item.title.trim(), item.text.trim())
                    .filter { it.isNotEmpty() }
                    .joinToString("：")
                    .take(NOTIFICATION_PREVIEW_CHARS)
            }.filter { it.isNotEmpty() }
            if (previews.isNotEmpty()) {
                val suffix = if (group.size > previews.size) {
                    "（另有 ${group.size - previews.size} 条已折叠）"
                } else {
                    ""
                }
                folded += "[${first.packageName}] ${previews.joinToString(" / ")}$suffix"
            }
            index = next
        }
        // 子上限钳制：整条丢弃尾部信号，防挤占会话信号与日预算。
        val clamped = mutableListOf<String>()
        var total = 0
        for (signal in folded) {
            if (total + signal.length > MAX_NOTIFICATION_CHARS) break
            clamped += signal
            total += signal.length
        }
        return clamped
    }

    /** 日历窗口内容摘要：事件行拼接 SHA-256，窗口不变即无信号。 */
    fun calendarDigest(events: List<CalendarEvent>): String {
        val joined = events.joinToString("\n") {
            "${it.beginMs}|${it.endMs}|${it.allDay}|${it.title.trim()}"
        }
        return MessageDigest.getInstance("SHA-256")
            .digest(joined.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    fun formatCalendarSignal(events: List<CalendarEvent>): String {
        val format = SimpleDateFormat("MM-dd HH:mm", Locale.ROOT)
        return events.take(MAX_CALENDAR_EVENTS).joinToString("\n") { event ->
            val whenText = if (event.allDay) {
                SimpleDateFormat("MM-dd", Locale.ROOT).format(Date(event.beginMs)) + " 全天"
            } else {
                format.format(Date(event.beginMs))
            }
            "$whenText ${event.title.trim().take(80)}"
        }.take(MAX_CALENDAR_CHARS)
    }

    /** 通知采集下限：首次回溯 24 小时，水位线再旧也钳在 7 天内。 */
    fun notificationSinceMs(watermarkMs: Long?, nowMs: Long): Long {
        val floor = nowMs - MAX_LOOKBACK_MS
        val since = watermarkMs ?: (nowMs - FIRST_LOOKBACK_MS)
        return maxOf(since, floor)
    }

    // ── Android 采集 ──────────────────────────────────────────────────────

    suspend fun collect(
        context: Context,
        database: EtaDatabase,
        assistantId: String,
        nowMs: Long = System.currentTimeMillis(),
        suppressed: (String) -> Boolean = { false },
    ): SourceResult {
        val watermarks = database.mindPulseDao().watermarks(assistantId)
            .associateBy { it.conversationId }
        val signals = mutableListOf<MindPulseCollector.ExternalSignal>()
        val pending = mutableListOf<MindPulseWatermarkEntity>()

        if (Prefs.isMindCalendarSourceEnabled()) {
            collectCalendar(context, assistantId, nowMs, watermarks[CALENDAR_WATERMARK_KEY], suppressed)
                ?.let { (signal, watermark) ->
                    if (signal != null) signals += signal
                    pending += watermark
                }
        }
        if (Prefs.isMindNotificationSourceEnabled()) {
            collectNotifications(
                context, assistantId, nowMs, watermarks[NOTIFICATION_WATERMARK_KEY], suppressed,
            )?.let { (sourceSignals, watermark) ->
                signals += sourceSignals
                if (watermark != null) pending += watermark
            }
        }
        return SourceResult(signals = signals, pendingWatermarks = pending)
    }

    private fun collectCalendar(
        context: Context,
        assistantId: String,
        nowMs: Long,
        watermark: MindPulseWatermarkEntity?,
        suppressed: (String) -> Boolean,
    ): Pair<MindPulseCollector.ExternalSignal?, MindPulseWatermarkEntity>? {
        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return null // 无权限整源跳过，不弹窗索要
        }
        val begin = nowMs - CALENDAR_PAST_MS
        val end = nowMs + CALENDAR_FUTURE_MS
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(begin.toString())
            .appendPath(end.toString())
            .build()
        val events = runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(
                    CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.END,
                    CalendarContract.Instances.TITLE,
                    CalendarContract.Instances.ALL_DAY,
                ),
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { cursor ->
                buildList {
                    while (cursor.moveToNext() && size < MAX_CALENDAR_EVENTS) {
                        val title = cursor.getString(2)?.trim().orEmpty()
                        if (title.isEmpty() || suppressed(title)) continue
                        add(
                            CalendarEvent(
                                beginMs = cursor.getLong(0),
                                endMs = cursor.getLong(1),
                                title = title.take(80),
                                allDay = cursor.getInt(3) != 0,
                            ),
                        )
                    }
                }
            } ?: emptyList()
        }.getOrDefault(emptyList())
        val digest = calendarDigest(events)
        val pending = MindPulseWatermarkEntity(
            assistantId = assistantId,
            conversationId = CALENDAR_WATERMARK_KEY,
            lastMessageId = digest,
            lastSortIndex = 0,
            updatedAt = nowMs,
        )
        if (events.isEmpty() || digest == watermark?.lastMessageId) {
            return null to pending
        }
        val signal = MindPulseCollector.ExternalSignal(
            source = MindPulseCollector.ExternalSource.CALENDAR,
            trustLevel = "T2",
            text = formatCalendarSignal(events),
        )
        return signal to pending
    }

    private fun collectNotifications(
        context: Context,
        assistantId: String,
        nowMs: Long,
        watermark: MindPulseWatermarkEntity?,
        suppressed: (String) -> Boolean,
    ): Pair<List<MindPulseCollector.ExternalSignal>, MindPulseWatermarkEntity?>? {
        if (!AgentNotificationHistoryService.isEnabled(context)) return null
        val watermarkMs = watermark?.lastMessageId?.toLongOrNull()
        val since = notificationSinceMs(watermarkMs, nowMs)
        val rows = runCatching {
            NotificationHistoryRepository(context).recentSince(since, limit = 80)
        }.getOrDefault(emptyList())
        if (rows.isEmpty()) return emptyList<MindPulseCollector.ExternalSignal>() to null
        val latest = rows.maxOf { it.postedAt }
        val folded = filterAndFoldNotifications(
            raw = rows.map {
                RawNotification(it.packageName, it.title.orEmpty(), it.text.orEmpty(), it.postedAt)
            },
            excludedPackages = Prefs.mindNotificationExcludedPackages(),
            suppressed = suppressed,
        )
        // 被过滤掉的也推进水位线，不反复重扫；提交时机由协调器控制。
        val pending = MindPulseWatermarkEntity(
            assistantId = assistantId,
            conversationId = NOTIFICATION_WATERMARK_KEY,
            lastMessageId = latest.toString(),
            lastSortIndex = 0,
            updatedAt = nowMs,
        )
        val signals = folded.map { text ->
            MindPulseCollector.ExternalSignal(
                source = MindPulseCollector.ExternalSource.NOTIFICATION,
                trustLevel = "T3",
                text = text,
            )
        }
        return signals to pending
    }
}
