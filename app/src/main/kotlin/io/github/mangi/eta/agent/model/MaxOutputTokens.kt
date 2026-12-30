package io.github.mangi.eta.agent.model

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * 模型最大输出上限的上下文窗口裁剪。
 *
 * 这是上游 ProtocolCompat.resolveMaxOutputTokens/clampMaxTokensToContext 的最小等价适配：
 * 不引入协议层重构，只统一各 YuNke 请求构建器共用的数值语义。
 */
internal object MaxOutputTokens {
    const val OPENAI_RESPONSES_MIN_OUTPUT_TOKENS = 16

    private const val CONTEXT_SAFETY_TOKENS = 4_096
    private const val CONTEXT_SAFETY_RATIO = 0.15
    private const val MIN_OUTPUT_WITH_RATIO_MARGIN = 32_768
    private const val MIN_CLAMPED_MAX_TOKENS = 1_024

    /**
     * 按上下文窗口与估算输入字符长度裁切可选的最大输出上限。
     *
     * 仅在模型存在有效输出上限时返回结果；若目录误标为不小于上下文窗口则先做半窗保护，
     * 再按当前请求占用动态收缩，避免长对话触发超窗 400。
     */
    fun resolve(
        requestedMaxTokens: Int?,
        contextWindow: Int?,
        estimatedInputChars: Int,
        minFloor: Int = 1,
    ): Int? {
        val raw = requestedMaxTokens?.takeIf { it > 0 } ?: return null
        val window = contextWindow?.takeIf { it > 0 }
        val capped = if (window != null && raw >= window) {
            (window / 2).coerceAtLeast(minFloor)
        } else {
            raw
        }
        val estimatedInputTokens = (estimatedInputChars / 4).coerceAtLeast(0)
        return clampToContext(
            requestedMaxTokens = capped,
            contextWindow = window,
            estimatedInputTokens = estimatedInputTokens,
        ).coerceAtLeast(minFloor)
    }

    /**
     * 部分网关会在路由前预检 input_tokens + max_tokens <= context_window；
     * 长会话逼近压缩阈值前动态收缩单轮输出预算，避免固定大上限直接触发 400。
     */
    private fun clampToContext(
        requestedMaxTokens: Int,
        contextWindow: Int?,
        estimatedInputTokens: Int,
    ): Int {
        val window = contextWindow?.takeIf { it > 0 } ?: return requestedMaxTokens.coerceAtLeast(1)
        val input = estimatedInputTokens.coerceAtLeast(0)
        val ratioMargin = max(CONTEXT_SAFETY_TOKENS, ceil(input * CONTEXT_SAFETY_RATIO).toInt())
        var room = window - input - ratioMargin
        if (room < MIN_OUTPUT_WITH_RATIO_MARGIN) {
            room = min(MIN_OUTPUT_WITH_RATIO_MARGIN, window - input - CONTEXT_SAFETY_TOKENS)
        }
        val floor = min(MIN_CLAMPED_MAX_TOKENS, requestedMaxTokens).coerceAtLeast(1)
        return min(requestedMaxTokens, max(floor, room))
    }
}
