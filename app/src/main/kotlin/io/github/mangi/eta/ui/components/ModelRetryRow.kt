package io.github.mangi.eta.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.model.ModelRetryInfoUi
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.ceil

/**
 * 模型重试的单行时间线节点（移植自上游 ModelRetryRow，几何对齐 YuNke 工作过程卡）：
 * - 进行中：单行倒计时 + 图标脉冲，不加卡片外壳、不显示复制按钮；
 * - 已恢复：收束为「重试 N 次后恢复」的静默过去式；
 * - 未恢复 / 历史记录：同样保持单行次要文本，点击可按需展开原因与退避细节。
 *
 * [compact] 为 true 时渲染在工作过程卡片内部（与思考/工具行同一前导槽位），
 * 为 false 时是无相邻步骤的独立行。
 */
@Composable
internal fun ModelRetryRow(
    message: SystemNoticeMessageUi,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val label = rememberModelRetryStatusText(message)
    val metaLine = rememberModelRetryMetaText(message)
    val canExpand = metaLine != null && !message.running
    var expanded by rememberSaveable(message.id) { mutableStateOf(false) }
    val pulseAlpha = rememberActivePulse(active = message.running, label = "retry_pulse")

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 10.dp else 20.dp, vertical = 2.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (canExpand) {
                        Modifier.clickable(interactionSource = null, indication = null) {
                            expanded = !expanded
                        }
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 4.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 与思考/工具行共用同一前导槽位，保证卡片内左边缘对齐。
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier
                    .size(15.dp)
                    .graphicsLayer { alpha = if (message.running) pulseAlpha() else 1f },
                tint = if (message.running) {
                    MiuixTheme.colorScheme.primary
                } else {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.8f)
                },
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MiuixTheme.textStyles.body2,
                color = if (message.running) {
                    MiuixTheme.colorScheme.onSurface
                } else {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (canExpand) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f),
                )
            }
        }
        AnimatedVisibility(
            visible = canExpand && expanded,
            enter = tailDetailsEnter(fromBottom = false),
            exit = tailDetailsExit(toBottom = false),
        ) {
            Box(
                modifier = Modifier.padding(start = 27.dp, end = 4.dp, bottom = 6.dp),
            ) {
                Text(
                    text = metaLine.orEmpty(),
                    style = MiuixTheme.textStyles.body2.copy(fontSize = 12.sp, lineHeight = 17.sp),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.78f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 工作过程标题与时间线节点共用的单行重试文案。 */
@Composable
internal fun rememberModelRetryStatusText(message: SystemNoticeMessageUi): String {
    val info = message.retryInfo ?: return stringResource(R.string.system_notice_model_retry)
    if (!message.running) {
        return pluralStringResource(
            if (info.recovered) R.plurals.work_retry_recovered else R.plurals.work_retry_unrecovered,
            info.attempt,
            info.attempt,
        )
    }
    val remainingSeconds = rememberRetryCountdownSeconds(message.id, info)
    val reasonLabel = retryReasonLabel(info.reasonCode)
    return if (remainingSeconds > 0) {
        stringResource(
            R.string.work_retry_countdown,
            reasonLabel,
            remainingSeconds,
            info.attempt,
            info.maxAttempts,
        )
    } else {
        stringResource(
            R.string.work_retry_now,
            reasonLabel,
            info.attempt,
            info.maxAttempts,
        )
    }
}

@Composable
private fun rememberRetryCountdownSeconds(messageId: String, info: ModelRetryInfoUi): Int {
    val initialRemaining = remember(messageId, info.attempt, info.delayMs, info.scheduledAtEpochMs) {
        computeRemainingSeconds(info, nowEpochMs = System.currentTimeMillis())
    }
    var remaining by remember(messageId, info.attempt, info.delayMs, info.scheduledAtEpochMs) {
        mutableIntStateOf(initialRemaining)
    }
    LaunchedEffect(messageId, info.attempt, info.delayMs, info.scheduledAtEpochMs) {
        val anchorEpochMs = info.scheduledAtEpochMs.takeIf { it > 0L } ?: System.currentTimeMillis()
        while (true) {
            val next = computeRemainingSeconds(
                info.copy(scheduledAtEpochMs = anchorEpochMs),
                nowEpochMs = System.currentTimeMillis(),
            )
            remaining = next
            if (next <= 0) break
            delay(500L)
        }
    }
    return remaining
}

private fun computeRemainingSeconds(info: ModelRetryInfoUi, nowEpochMs: Long): Int {
    if (info.delayMs <= 0) return 0
    val remainingMs = if (info.scheduledAtEpochMs > 0L) {
        info.scheduledAtEpochMs + info.delayMs - nowEpochMs
    } else {
        info.delayMs.toLong()
    }
    return if (remainingMs <= 0L) 0 else ceil(remainingMs / 1_000.0).toInt()
}

@Composable
private fun rememberModelRetryMetaText(message: SystemNoticeMessageUi): String? {
    val info = message.retryInfo ?: return message.detail?.takeIf(String::isNotBlank)
    val reasonLabel = retryReasonLabel(info.reasonCode)
    val rawCode = info.reasonCode.takeIf(String::isNotBlank)
    val parts = buildList {
        add(if (rawCode != null) "$reasonLabel ($rawCode)" else reasonLabel)
        if (info.maxAttempts > 0) {
            add(stringResource(R.string.work_retry_meta_attempt, info.attempt, info.maxAttempts))
        }
        val backoffSeconds = (info.delayMs / 1_000).coerceAtLeast(0)
        if (backoffSeconds > 0) {
            add(stringResource(R.string.work_retry_meta_backoff, backoffSeconds))
        }
    }
    return parts.joinToString(" · ").takeIf(String::isNotBlank)
}

@Composable
private fun retryReasonLabel(reasonCode: String): String {
    val normalized = reasonCode.trim().uppercase()
    return stringResource(
        when {
            normalized == "MODEL_TIMEOUT" || normalized in TIMEOUT_CODES ->
                R.string.work_retry_reason_timeout
            normalized == "HTTP_429" -> R.string.work_retry_reason_rate_limit
            normalized == "HTTP_503" || normalized == "HTTP_529" ->
                R.string.work_retry_reason_overloaded
            normalized == "HTTP_500" || normalized == "HTTP_502" ->
                R.string.work_retry_reason_server
            else -> R.string.work_retry_reason_connection
        },
    )
}

private val TIMEOUT_CODES = setOf("HTTP_408", "HTTP_504", "HTTP_524")
