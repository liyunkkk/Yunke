package io.github.mangi.eta.ui.markdown

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.ui.app.LocalTintedSurfacePalette
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 正文与思考共用同一套渲染器，只在字号、颜色与留白上区分层级。 */
internal enum class MarkdownTone { Answer, Thinking }

/**
 * 一次渲染所需的全部样式。按主题与语气整体记忆，块级组件只读取不再推导，
 * 避免每个段落各自拼一遍 TextStyle。
 */
@Immutable
internal class MarkdownStyle(
    val tone: MarkdownTone,
    val body: TextStyle,
    private val headings: List<TextStyle>,
    val code: TextStyle,
    val table: TextStyle,
    val textColor: Color,
    val secondaryColor: Color,
    val markerColor: Color,
    val dividerColor: Color,
    val codeBackground: Color,
    val tableHeaderBackground: Color,
    val inline: MarkdownInlineStyle,
    val codeHeaderBackground: Color = Color.Transparent,
    val codeOutline: Color = Color.Transparent,
) {
    val listMarkerText: TextStyle = body.copy(fontWeight = FontWeight.Normal, fontFeatureSettings = "'tnum' 1")

    fun withInline(next: MarkdownInlineStyle): MarkdownStyle = MarkdownStyle(
        tone, body, headings, code, table, textColor, secondaryColor, markerColor,
        dividerColor, codeBackground, tableHeaderBackground, next,
        codeHeaderBackground, codeOutline,
    )
    fun heading(level: Int): TextStyle = headings[(level - 1).coerceIn(0, headings.lastIndex)]

    /** 引用块内的弱化样式：文字退到次要色，结构与字号不变。 */
    fun muted(): MarkdownStyle = MarkdownStyle(
        tone = tone,
        body = body.copy(color = secondaryColor),
        headings = headings.map { it.copy(color = secondaryColor) },
        code = code,
        table = table.copy(color = secondaryColor),
        textColor = secondaryColor,
        secondaryColor = secondaryColor,
        markerColor = markerColor,
        dividerColor = dividerColor,
        codeBackground = codeBackground,
        tableHeaderBackground = tableHeaderBackground,
        inline = inline,
        codeHeaderBackground = codeHeaderBackground,
        codeOutline = codeOutline,
    )
}

/** 聊天使用独立字阶；保留系统字体、字号缩放和无障碍字重调节。 */
internal fun chatMarkdownBodyStyle(tone: MarkdownTone, color: Color): TextStyle {
    val answer = tone == MarkdownTone.Answer
    return TextStyle(
        color = color,
        fontSize = if (answer) 16.sp else 14.sp,
        lineHeight = if (answer) ANSWER_LINE_HEIGHT_SP.sp else THINKING_LINE_HEIGHT_SP.sp,
        fontWeight = FontWeight.Normal,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
}

@Composable
internal fun rememberMarkdownStyle(tone: MarkdownTone): MarkdownStyle {
    val colors = MiuixTheme.colorScheme
    // Read immutable colors outside remember: Miuix updates the provider in place.
    val onSurface = colors.onSurface
    val secondaryColor = colors.onSurfaceVariantSummary
    val primary = colors.primary
    val outline = colors.outline
    val surfaceContainer = colors.surfaceContainer
    val palette = LocalTintedSurfacePalette.current
    return remember(tone, onSurface, secondaryColor, primary, outline, surfaceContainer, palette) {
        val answer = tone == MarkdownTone.Answer
        val textColor = if (answer) onSurface else secondaryColor
        val body = chatMarkdownBodyStyle(tone, textColor)
        val heading = body.copy(fontWeight = FontWeight.SemiBold)
        val headings = if (answer) {
            listOf(
                heading.copy(fontSize = 20.sp, lineHeight = 28.sp),
                heading.copy(fontSize = 18.sp, lineHeight = 25.2.sp),
                heading.copy(fontSize = 16.5.sp, lineHeight = 24.sp),
                heading.copy(lineHeight = 23.2.sp),
                heading.copy(fontSize = 15.sp, lineHeight = 21.75.sp),
            )
        } else {
            listOf(heading.copy(fontSize = 15.sp))
        }
        MarkdownStyle(
            tone = tone,
            body = body,
            headings = headings,
            code = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = if (answer) 13.sp else 12.sp,
                lineHeight = if (answer) 20.sp else 18.sp,
                color = textColor,
            ),
            table = body.copy(fontSize = if (answer) 14.sp else 13.sp, lineHeight = if (answer) 21.sp else 19.sp),
            textColor = textColor,
            secondaryColor = secondaryColor,
            markerColor = if (answer) onSurface.copy(alpha = 0.55f) else secondaryColor,
            dividerColor = outline.copy(alpha = 0.6f),
            codeBackground = palette?.codeBg ?: surfaceContainer,
            tableHeaderBackground = palette?.codeHeader ?: surfaceContainer,
            inline = MarkdownInlineStyle(
                linkColor = primary,
                codeBackground = palette?.codeBg ?: onSurface.copy(alpha = 0.07f),
            ),
            codeHeaderBackground = palette?.codeHeader ?: Color.Transparent,
            codeOutline = palette?.codeOutline ?: Color.Transparent,
        )
    }
}

/**
 * 相邻块之间的留白。源码中的空行只用于切分块，不直接占据高度；可见间距按语义分配：
 * 段落之间约半行，标题前更宽以开启新段落，标题后收紧使其贴近所属内容。
 */
internal fun markdownBlockGap(previous: MarkdownBlock?, current: MarkdownBlock, tone: MarkdownTone): TextUnit {
    if (previous == null) return 0.sp
    val gap = when {
        current is MarkdownHeading && previous is MarkdownHeading -> 8f
        current is MarkdownHeading -> if (current.level <= 2) 22f else 18f
        previous is MarkdownHeading -> 8f
        previous is MarkdownParagraph && current is MarkdownParagraph -> 12f
        else -> 14f
    }
    val scale = if (tone == MarkdownTone.Answer) 1f else THINKING_GAP_SCALE
    return (gap * scale).sp
}

/** 紧凑列表项内部（例如段落后紧跟子列表）只保留很小的间距。 */
internal fun markdownCompactGap(previous: MarkdownBlock?, tone: MarkdownTone): TextUnit =
    if (previous == null) 0.sp else if (tone == MarkdownTone.Answer) 4.sp else 3.sp

internal const val ANSWER_LINE_HEIGHT_SP = 26
internal const val THINKING_LINE_HEIGHT_SP = 22
private const val THINKING_GAP_SCALE = 0.75f
