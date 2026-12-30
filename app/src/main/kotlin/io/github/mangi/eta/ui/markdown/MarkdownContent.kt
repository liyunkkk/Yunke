package io.github.mangi.eta.ui.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Feedback
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Report
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.components.StatusSuccess
import io.github.mangi.eta.ui.components.StatusWarning
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 绘制一份已解析的 [MarkdownDocument]。
 *
 * 每个块以源码偏移作为组合 key；未变化的块是同一个实例，组合期直接跳过。传入
 * [reveal] 时文本块接入逐字显现：排版仍然一次完成，帧间推进只让绘制失效。
 * 文档与块有独立 display-list 边界，尾部显现不再把已完成兄弟块一起重新录制。
 */
@Composable
internal fun MarkdownContent(
    document: MarkdownDocument,
    style: MarkdownStyle,
    modifier: Modifier = Modifier,
    reveal: SmoothTextRevealCoordinator? = null,
) {
    val scope = remember(style, reveal) { MarkdownRenderScope(style, reveal) }
    MarkdownBlockColumn(blocks = document.blocks, scope = scope, compact = false,
        modifier = modifier.markdownDocumentDrawLayer())
}

@Immutable
private class MarkdownRenderScope(
    val style: MarkdownStyle,
    val reveal: SmoothTextRevealCoordinator?,
) {
    fun muted() = MarkdownRenderScope(style.muted(), reveal)
}

/** 嵌套列表的层级只影响 marker 字形，用 CompositionLocal 传递，块组件不必逐层转发。 */
private val LocalListDepth = compositionLocalOf { 0 }

@Composable
private fun MarkdownBlockColumn(
    blocks: List<MarkdownBlock>,
    scope: MarkdownRenderScope,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    Column(modifier) {
        blocks.forEachIndexed { index, block ->
            key(block.offset) {
                val previous = blocks.getOrNull(index - 1)
                val gap = if (compact) {
                    markdownCompactGap(previous, scope.style.tone)
                } else {
                    markdownBlockGap(previous, block, scope.style.tone)
                }
                if (gap.value > 0f) {
                    Spacer(
                        Modifier
                            .collapseUntilRevealStarted(scope.reveal, block.firstRevealKey())
                            .height(with(density) { gap.toDp() }),
                    )
                }
                // Preserve a separate recording for decorations/compound blocks too. Nested
                // columns and list items have their own boundaries, so a long list/quote is
                // not flattened back into a single recording when its tail changes.
                Box(Modifier.markdownBlockDrawLayer(scope.style.tone == MarkdownTone.Answer),
                    propagateMinConstraints = true) {
                    MarkdownBlockView(block, scope)
                }
            }
        }
    }
}

/**
 * 块内第一个参与逐字显现的 key（移植自 Mangi 47a43243，适配 YuNke 块模型：
 * 无 MarkdownMath，代码块本身是文本块）。
 */
private fun MarkdownBlock.firstRevealKey(): RevealBlockKey? = when (this) {
    is MarkdownTextBlock -> if (text.isNotEmpty()) revealKey else null
    is MarkdownList -> items.firstNotNullOfOrNull { item ->
        item.markerRevealKey ?: item.blocks.firstNotNullOfOrNull(MarkdownBlock::firstRevealKey)
    }
    is MarkdownQuote -> blocks.firstNotNullOfOrNull(MarkdownBlock::firstRevealKey)
    is MarkdownAlert -> blocks.firstNotNullOfOrNull(MarkdownBlock::firstRevealKey)
    is MarkdownTable -> header.firstNotNullOfOrNull { if (it.text.isNotEmpty()) it.revealKey else null }
        ?: rows.firstNotNullOfOrNull { row ->
            row.firstNotNullOfOrNull { if (it.text.isNotEmpty()) it.revealKey else null }
        }
    is MarkdownRule -> null
}

/**
 * 逐字显现推进到当前块之前，仍保持子测量（确保内部 Text 的 `onTextLayout` 注册到
 * [SmoothTextRevealCoordinator]），但将布局高度折合为 0 且不绘制，防止未显现的段间距、
 * 列表圆点或容器边框在流式末尾撑出大块空白（47a43243）。
 *
 * 通过按块 `derivedStateOf` 将 `started` 集合变更收敛为单块布尔跃迁，保证每新开一块只唤醒
 * 该块自身布局（O(1)），不触发前面已显现块或后续未显现块的重复测量。
 */
@Composable
private fun Modifier.collapseUntilRevealStarted(
    reveal: SmoothTextRevealCoordinator?,
    revealKey: RevealBlockKey?,
    hideWhenKeyNull: Boolean = false,
): Modifier {
    if (reveal == null) return this
    if (revealKey == null && !hideWhenKeyNull) return this
    val startedState = remember(reveal, revealKey) {
        derivedStateOf { revealKey != null && revealKey in reveal.started.value }
    }
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        if (startedState.value) {
            layout(placeable.width, placeable.height) {
                placeable.place(0, 0)
            }
        } else {
            layout(placeable.width, 0) {}
        }
    }
}

@Composable
private fun MarkdownBlockView(block: MarkdownBlock, scope: MarkdownRenderScope) {
    when (block) {
        is MarkdownParagraph -> MarkdownText(block, scope.style.body, scope)
        is MarkdownHeading -> MarkdownText(
            block = block,
            style = scope.style.heading(block.level),
            scope = scope,
            modifier = Modifier.semantics { heading() },
        )
        is MarkdownCode -> MarkdownCodeBlock(block, scope)
        is MarkdownQuote -> MarkdownQuoteBlock(block, scope)
        is MarkdownAlert -> MarkdownAlertBlock(block, scope)
        is MarkdownList -> MarkdownListBlock(block, scope)
        is MarkdownTable -> MarkdownTableBlock(block, scope)
        is MarkdownTableCell -> MarkdownText(block, scope.style.table, scope)
        is MarkdownRule -> Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .height(0.5.dp)
                .background(scope.style.dividerColor),
        )
    }
}

@Composable
private fun MarkdownText(
    block: MarkdownTextBlock,
    style: TextStyle,
    scope: MarkdownRenderScope,
    modifier: Modifier = Modifier,
    softWrap: Boolean = true,
) {
    val reveal = scope.reveal
    val images = remember(block.text) {
        block.text.getStringAnnotations(DOCUMENT_IMAGE_TAG, 0, block.text.length)
    }
    if (images.isNotEmpty()) {
        val ranges = remember(block.text) {
            io.github.mangi.eta.ui.components.chatImageParagraphRanges(
                block.text.text, images.map {
                    io.github.mangi.eta.ui.components.ChatImageParagraphRange(it.start, it.end, it.item)
                },
            )
        }
        Column(modifier) {
            ranges.forEach { part ->
                if (part.source != null) {
                    io.github.mangi.eta.ui.components.ChatDocumentImage(part.source)
                } else {
                    // Preserve the prior image-paragraph exception: captions remain selectable
                    // and do not create artificial reveal identities from rendered offsets.
                    MarkdownText(MarkdownParagraph(block.offset + part.start,
                        block.text.subSequence(part.start, part.end)), style,
                        remember(scope) { MarkdownRenderScope(scope.style, null) }, softWrap = softWrap)
                }
            }
        }
        return
    }
    // Keep one text metric mode for live and reopened replies. The fractional reveal clip
    // needs these unrounded positions, so the static path uses them too.
    val leafStyle = remember(style) { style.copy(textMotion = TextMotion.Animated) }
    val drawModifier = modifier.markdownBlockDrawLayer(scope.style.tone == MarkdownTone.Answer)
    // 空单元格没有可显现的文字，也不占用显现协调器的 key。
    if (reveal == null || block.text.isEmpty()) {
        DocumentText(block.text, leafStyle, scope.style, drawModifier, softWrap)
        return
    }
    val revealState = rememberSmoothTextRevealState(block.revealKey, reveal)
    DocumentText(
        text = block.text,
        style = leafStyle,
        markdownStyle = scope.style,
        softWrap = softWrap,
        // Decorations and glyphs both stay inside this clip and the retained draw layer.
        modifier = drawModifier.smoothTextReveal(revealState),
        onTextLayout = { layout -> revealState.onTextLayout(block.text.text, layout) },
    )
}

/** Preserve selection dragging over links without clickable child overlays. */
@Composable
private fun DocumentText(
    text: AnnotatedString,
    style: TextStyle,
    markdownStyle: MarkdownStyle,
    modifier: Modifier = Modifier,
    softWrap: Boolean = true,
    onTextLayout: (TextLayoutResult) -> Unit = {},
) {
    val hasLinks = remember(text) { text.getLinkAnnotations(0, text.length).isNotEmpty() }
    val codeRanges = remember(text) { text.getStringAnnotations(DOCUMENT_INLINE_CODE_TAG, 0, text.length) }
    val codeLayout = if (codeRanges.isNotEmpty()) remember { mutableStateOf<TextLayoutResult?>(null) } else null
    val decorated = if (codeLayout == null) modifier else modifier.drawInlineCodeChips(
        layout = codeLayout,
        text = text.text,
        ranges = codeRanges,
        fill = markdownStyle.inline.codeBackground,
        outline = markdownStyle.codeOutline.takeUnless { it == Color.Transparent }
            ?: markdownStyle.textColor.copy(alpha = 0.16f),
    )
    val reportLayout = if (codeLayout == null) onTextLayout else { result: TextLayoutResult ->
        codeLayout.value = result
        onTextLayout(result)
    }
    if (hasLinks) ChatSelectableText(text, style, decorated, reportLayout, softWrap)
    else Text(text = text, style = style, modifier = decorated, softWrap = softWrap, onTextLayout = reportLayout)
}

// ── 代码块 ──────────────────────────────────────────────────────────────

@Composable
private fun MarkdownCodeBlock(block: MarkdownCode, scope: MarkdownRenderScope) {
    val style = scope.style
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .collapseUntilRevealStarted(scope.reveal, block.firstRevealKey(), hideWhenKeyNull = true)
            .squircleSurface(color = style.codeBackground, cornerRadius = 12.dp)
            .then(if (style.codeOutline == Color.Transparent) Modifier else Modifier
                .squircleClip(cornerRadius = 12.dp)
                .squircleBorder(width = 0.5.dp, color = style.codeOutline, cornerRadius = 12.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(style.codeHeaderBackground)
                .padding(start = 14.dp, end = 4.dp, top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = block.language ?: stringResource(R.string.markdown_code_block),
                style = MiuixTheme.textStyles.footnote2,
                color = style.secondaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            CopyButton(text = block.text.text, tint = style.secondaryColor)
        }
        // 代码不折行，长行横向滚动，保留缩进与对齐。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
        ) {
            MarkdownText(block, style.code, scope, softWrap = false)
        }
    }
}

@Composable
private fun CopyButton(text: String, tint: Color) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1_400)
            copied = false
        }
    }
    // miuix IconButton always builds an offscreen squircle layer even for its default
    // transparent background, which showed up as thousands of "alpha caused saveLayer"
    // records per scroll pass. This button is transparent, so the mask only ever carved
    // invisible pixels: keep the same 32dp hit target, role, interaction and icon, and
    // let it draw as a plain button.
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 32.dp, minHeight = 32.dp)
            .clickable(
                role = Role.Button,
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = {
                    @Suppress("DEPRECATION")
                    clipboard.setText(AnnotatedString(text))
                    copied = true
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
            contentDescription = stringResource(if (copied) R.string.copy_copied else R.string.copy_code),
            modifier = Modifier.size(14.dp),
            tint = if (copied) MiuixTheme.colorScheme.primary else tint,
        )
    }
}

// ── 引用与提示 ──────────────────────────────────────────────────────────

@Composable
private fun MarkdownQuoteBlock(block: MarkdownQuote, scope: MarkdownRenderScope) {
    val barColor = scope.style.dividerColor
    val mutedScope = remember(scope) { scope.muted() }
    MarkdownBlockColumn(
        blocks = block.blocks,
        scope = mutedScope,
        compact = false,
        modifier = Modifier
            .collapseUntilRevealStarted(scope.reveal, block.firstRevealKey(), hideWhenKeyNull = true)
            .fillMaxWidth()
            .drawBehind {
                val width = 3.dp.toPx()
                drawLine(
                    color = barColor,
                    start = Offset(width / 2, width / 2),
                    end = Offset(width / 2, size.height - width / 2),
                    strokeWidth = width,
                    cap = StrokeCap.Round,
                )
            }
            .padding(start = 14.dp),
    )
}

@Composable
private fun MarkdownAlertBlock(block: MarkdownAlert, scope: MarkdownRenderScope) {
    val accent = block.kind.accentColor()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .collapseUntilRevealStarted(scope.reveal, block.firstRevealKey(), hideWhenKeyNull = true)
            .squircleSurface(color = accent.copy(alpha = 0.08f), cornerRadius = 12.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = block.kind.icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = accent,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(block.kind.label),
                style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.SemiBold),
                color = accent,
            )
        }
        if (block.blocks.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            MarkdownBlockColumn(blocks = block.blocks, scope = scope, compact = false)
        }
    }
}

private val MarkdownAlertKind.icon: ImageVector
    get() = when (this) {
        MarkdownAlertKind.Note -> Icons.Rounded.Info
        MarkdownAlertKind.Tip -> Icons.Rounded.Lightbulb
        MarkdownAlertKind.Important -> Icons.Rounded.Feedback
        MarkdownAlertKind.Warning -> Icons.Rounded.Warning
        MarkdownAlertKind.Caution -> Icons.Rounded.Report
    }

private val MarkdownAlertKind.label: Int
    get() = when (this) {
        MarkdownAlertKind.Note -> R.string.markdown_alert_note
        MarkdownAlertKind.Tip -> R.string.markdown_alert_tip
        MarkdownAlertKind.Important -> R.string.markdown_alert_important
        MarkdownAlertKind.Warning -> R.string.markdown_alert_warning
        MarkdownAlertKind.Caution -> R.string.markdown_alert_caution
    }

@Composable
private fun MarkdownAlertKind.accentColor(): Color = when (this) {
    MarkdownAlertKind.Note -> MiuixTheme.colorScheme.primary
    MarkdownAlertKind.Tip -> StatusSuccess
    MarkdownAlertKind.Important -> AlertImportantColor
    MarkdownAlertKind.Warning -> StatusWarning
    MarkdownAlertKind.Caution -> MiuixTheme.colorScheme.error
}

private val AlertImportantColor = Color(0xFF8B5CF6)

// ── 列表 ────────────────────────────────────────────────────────────────

@Composable
private fun MarkdownListBlock(block: MarkdownList, scope: MarkdownRenderScope) {
    val depth = LocalListDepth.current
    val answer = scope.style.tone == MarkdownTone.Answer
    val itemGap = when {
        block.loose -> if (answer) 10.dp else 8.dp
        else -> if (answer) 4.dp else 2.dp
    }
    val density = LocalDensity.current
    val em = with(density) { scope.style.body.fontSize.toDp() }
    val markerGap = em * 0.375f
    val minWidth = em * 1.375f
    // Measure scaled tabular digits instead of assuming a fixed dp width per digit.
    // Reserve two digits from the start so appending item 10 never shifts items 1–9.
    val numberWidth = if (block.ordered) {
        val digits = (block.items.lastOrNull()?.number ?: 1).toString().length.coerceAtLeast(2)
        val measurer = rememberTextMeasurer()
        val markerStyle = scope.style.listMarkerText
        val measured = remember(measurer, digits, markerStyle) {
            measurer.measure("8".repeat(digits) + ".", style = markerStyle, maxLines = 1, softWrap = false).size.width
        }
        with(density) { measured.toDp() } + markerGap
    } else {
        0.dp
    }
    val checkboxWidth = if (block.items.any { it.checked != null }) 18.dp + markerGap else 0.dp
    val markerWidth = maxOf(minWidth, numberWidth, checkboxWidth)
    Column(Modifier.fillMaxWidth()) {
        block.items.forEachIndexed { index, item ->
            key(item.offset) {
                val itemRevealKey = item.markerRevealKey
                    ?: item.blocks.firstNotNullOfOrNull(MarkdownBlock::firstRevealKey)
                if (index > 0) {
                    Spacer(
                        Modifier
                            .collapseUntilRevealStarted(scope.reveal, itemRevealKey, hideWhenKeyNull = true)
                            .height(itemGap),
                    )
                }
                MarkdownListItemRow(
                    item, block.ordered, !block.loose, depth, markerWidth, markerGap, scope,
                    modifier = Modifier.collapseUntilRevealStarted(
                        reveal = scope.reveal,
                        revealKey = itemRevealKey,
                        hideWhenKeyNull = true,
                    ),
                )
            }
        }
    }
}

@Composable
private fun MarkdownListItemRow(
    item: MarkdownListItem,
    ordered: Boolean,
    compact: Boolean,
    depth: Int,
    markerWidth: Dp,
    markerGap: Dp,
    scope: MarkdownRenderScope,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth().markdownBlockDrawLayer(scope.style.tone == MarkdownTone.Answer)) {
        ListMarker(item, ordered, depth, markerWidth, markerGap, scope)
        CompositionLocalProvider(LocalListDepth provides depth + 1) {
            MarkdownBlockColumn(
                blocks = item.blocks,
                scope = scope,
                compact = compact,
                modifier = Modifier.weight(1f).alignByBaseline(),
            )
        }
    }
}

@Composable
private fun RowScope.ListMarker(
    item: MarkdownListItem,
    ordered: Boolean,
    depth: Int,
    width: Dp,
    gap: Dp,
    scope: MarkdownRenderScope,
) {
    val style = scope.style
    val reveal = scope.reveal
    // 在 graphicsLayer 内读取显现进度：块开始显现只让 marker 图层更新，不触发重组。
    val visibility = Modifier.graphicsLayer {
        alpha = if (listMarkerVisible(reveal != null, item.markerRevealKey, reveal?.started?.value, item.containsImage)) 1f else 0f
    }
    val markerModifier = visibility.width(width).padding(end = gap)
    when {
        item.checked != null -> {
            val lineHeight = with(LocalDensity.current) { style.body.lineHeight.toDp() }
            Box(markerModifier.height(lineHeight), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (item.checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = if (item.checked) MiuixTheme.colorScheme.primary else style.markerColor,
                )
            }
        }
        ordered -> Text(
            text = "${item.number}.",
            style = style.listMarkerText,
            color = style.markerColor,
            textAlign = TextAlign.End,
            softWrap = false,
            maxLines = 1,
            modifier = markerModifier.alignByBaseline(),
        )
        else -> Text(
            text = BULLETS[depth % BULLETS.size],
            style = style.body,
            color = style.markerColor,
            textAlign = TextAlign.Center,
            modifier = markerModifier.alignByBaseline(),
        )
    }
}

/**
 * 流式正文里 marker 与该项第一段文字同时出现；没有文字的空项在显现期间保持隐藏，
 * 避免先冒出孤立的圆点。
 */
internal fun listMarkerVisible(
    revealActive: Boolean,
    markerKey: RevealBlockKey?,
    started: Set<RevealBlockKey>?,
    containsImage: Boolean = false,
): Boolean = !revealActive || (markerKey != null && started?.contains(markerKey) == true) ||
    (markerKey == null && containsImage)

private val BULLETS = listOf("•", "◦", "▪")

// ── 表格 ────────────────────────────────────────────────────────────────

/**
 * 列宽按内容自适应：每列取最宽单元格的自然宽度并限制在合理区间；总宽不足时按比例
 * 撑满可用宽度，超出时整体横向滚动。网格线与表头底色在绘制阶段按测量结果画出。
 */
@Composable
private fun MarkdownTableBlock(block: MarkdownTable, scope: MarkdownRenderScope) {
    val style = scope.style
    val bodyStyles = remember(style, block.alignments) {
        block.alignments.map { align -> style.table.copy(textAlign = align.textAlign) }
    }
    val headerStyles = remember(bodyStyles) {
        bodyStyles.map { it.copy(fontWeight = FontWeight.SemiBold) }
    }
    var grid by remember { mutableStateOf(TableGrid.Empty) }
    val lineColor = style.dividerColor
    val headerColor = style.tableHeaderBackground
    val columns = block.header.size
    val rows = remember(block) { listOf(block.header) + block.rows }

    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .collapseUntilRevealStarted(scope.reveal, block.firstRevealKey(), hideWhenKeyNull = true),
    ) {
        val availableWidth = constraints.maxWidth
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            Layout(
                modifier = Modifier
                    .squircleBorder(width = 0.5.dp, color = lineColor, cornerRadius = 12.dp)
                    .squircleClip(cornerRadius = 12.dp)
                    .drawBehind {
                        val current = grid
                        val headerHeight = current.rowHeights.firstOrNull() ?: return@drawBehind
                        drawRect(headerColor, size = Size(size.width, headerHeight.toFloat()))
                        val stroke = 0.5.dp.toPx()
                        var y = 0f
                        current.rowHeights.dropLast(1).forEach { height ->
                            y += height
                            drawLine(lineColor, Offset(0f, y), Offset(size.width, y), stroke)
                        }
                        var x = 0f
                        current.columnWidths.dropLast(1).forEach { width ->
                            x += width
                            drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), stroke)
                        }
                    },
                content = {
                    rows.forEachIndexed { rowIndex, row ->
                        row.forEachIndexed { column, cell ->
                            MarkdownText(
                                block = cell,
                                style = if (rowIndex == 0) headerStyles[column] else bodyStyles[column],
                                scope = scope,
                                // 单元格以固定宽度测量，不需要 fill；fill 会干扰列宽的固有尺寸查询。
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                },
            ) { measurables, _ ->
                val rowCount = measurables.size / columns
                val minWidth = TableMinColumnWidth.roundToPx()
                val maxWidth = TableMaxColumnWidth.roundToPx()
                val widths = IntArray(columns) { column ->
                    (0 until rowCount).maxOf { row ->
                        val cell = rows[row][column]
                        if (cell.text.getStringAnnotations(DOCUMENT_IMAGE_TAG, 0, cell.text.length).isNotEmpty())
                            maxWidth // Image host may subcompose: never ask it for intrinsic dimensions.
                        else measurables[row * columns + column].maxIntrinsicWidth(Constraints.Infinity)
                    }.coerceIn(minWidth, maxWidth)
                }
                val natural = widths.sum()
                if (natural in 1 until availableWidth) {
                    val extra = availableWidth - natural
                    var assigned = 0
                    for (column in 0 until columns) {
                        val share = if (column == columns - 1) {
                            extra - assigned
                        } else {
                            (extra.toLong() * widths[column] / natural).toInt()
                        }
                        widths[column] += share
                        assigned += share
                    }
                }
                val placeables = measurables.mapIndexed { index, measurable ->
                    measurable.measure(Constraints.fixedWidth(widths[index % columns]))
                }
                val heights = IntArray(rowCount) { row ->
                    (0 until columns).maxOf { column -> placeables[row * columns + column].height }
                }
                val next = TableGrid(widths.toList(), heights.toList())
                if (next != grid) grid = next
                layout(widths.sum(), heights.sum()) {
                    var y = 0
                    for (row in 0 until rowCount) {
                        var x = 0
                        for (column in 0 until columns) {
                            placeables[row * columns + column].place(x, y)
                            x += widths[column]
                        }
                        y += heights[row]
                    }
                }
            }
        }
    }
}

/** 测量结果供绘制阶段画网格；只在绘制中读取，写入不会引起重组。 */
@Immutable
private data class TableGrid(val columnWidths: List<Int>, val rowHeights: List<Int>) {
    companion object {
        val Empty = TableGrid(emptyList(), emptyList())
    }
}

private val MarkdownColumnAlign.textAlign: TextAlign
    get() = when (this) {
        MarkdownColumnAlign.Start -> TextAlign.Start
        MarkdownColumnAlign.Center -> TextAlign.Center
        MarkdownColumnAlign.End -> TextAlign.End
    }

private val TableMinColumnWidth = 72.dp
private val TableMaxColumnWidth = 260.dp
