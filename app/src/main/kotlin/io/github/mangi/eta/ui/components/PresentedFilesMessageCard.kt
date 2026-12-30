package io.github.mangi.eta.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.shape.CouiShape
import com.itos.coui.theme.CouiTheme
import io.github.mangi.eta.agent.deliverable.PresentFilesActivityPayload
import io.github.mangi.eta.agent.deliverable.formatDeliverableFileSize
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.haptics.TouchHaptics
import io.github.mangi.eta.ui.markdown.openStagedChatFile
import io.github.mangi.eta.ui.markdown.shareStagedChatFile
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.ToolActivityStatusUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 聊天流中的原生「交付文件卡片」（脱离「已完成 N 个步骤」折叠条，直接展示在对话正文）：
 * - 复刻 DSH Go 的交付体验：顶栏「交付了 N 个文件」+ 每行带类型徽章/图片缩略图、文件名、大小说明与操作菜单；
 * - 点击直达：APK 直接唤起系统安装器、图片直接进入全屏缩放画廊、HTML/PDF/ZIP 直接交给查看器或浏览器；
 * - 双皮肤自适应 COUI 与 Miuix（含浅色 / 深色 / OLED 纯黑）。
 */
@Composable
internal fun PresentedFilesMessageCard(
    message: ToolActivityMessageUi,
    modifier: Modifier = Modifier,
) {
    val payload = remember(message.command) { PresentFilesActivityPayload.decode(message.command) }
    val isCoui = LocalUiStyle.current == AppearanceUiStyle.COUI
    val dark = if (isCoui) CouiTheme.isDark else isLiquidGlassDark()
    val colors = MiuixTheme.colorScheme

    val outerShape = remember(isCoui) {
        if (isCoui) CouiShape(16.dp, 2.2f) else RoundedCornerShape(16.dp)
    }
    val rowShape = remember(isCoui) {
        if (isCoui) CouiShape(11.dp, 2.2f) else RoundedCornerShape(11.dp)
    }

    val outerFill = when {
        isCoui && dark -> Color(0xFF191C22)
        isCoui -> Color(0xFFF6F7FA)
        dark -> colors.surfaceContainer.copy(alpha = 0.85f)
        else -> colors.surfaceContainer.copy(alpha = 0.72f)
    }
    val outerBorder = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f)
    val rowFill = when {
        isCoui && dark -> Color(0xFF22262F)
        isCoui -> Color.White
        dark -> colors.surface.copy(alpha = 0.72f)
        else -> colors.surface
    }
    val rowBorder = if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.055f)

    val items = payload?.files.orEmpty()
    val isFailed = message.status == ToolActivityStatusUi.Failed || (items.isEmpty() && !payload?.errorMessage.isNullOrBlank())

    Column(
        modifier = modifier
            .fillMaxWidth()
            // The painted card shares the assistant body's 20 dp reading inset.
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .clip(outerShape)
            .background(outerFill, outerShape)
            .border(0.6.dp, outerBorder, outerShape)
            .semantics {
                contentDescription = if (items.isNotEmpty()) "交付了 ${items.size} 个文件" else "文件交付卡片"
            }
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // 顶栏：[3D 立方体图标] 交付了 N 个文件
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (isFailed) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = Color(0xFFDC2626),
                    modifier = Modifier.size(16.dp),
                )
            } else {
                DeliverableCubeIcon(
                    color = colors.onSurface,
                    modifier = Modifier.size(16.dp),
                )
            }
            val headerTitle = when {
                isFailed -> "文件交付失败"
                message.status == ToolActivityStatusUi.Running && items.isEmpty() -> "正在整理交付文件…"
                else -> "交付了 ${items.size} 个文件"
            }
            Text(
                text = headerTitle,
                style = MiuixTheme.textStyles.body2.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                ),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (isFailed) {
            Text(
                text = payload?.errorMessage ?: message.resultSummary ?: "无法定位要交付的文件",
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
            )
        } else {
            items.forEach { fileItem ->
                PresentedFileRow(
                    item = fileItem,
                    rowShape = rowShape,
                    rowFill = rowFill,
                    rowBorder = rowBorder,
                    dark = dark,
                )
            }
        }
    }
}

@Composable
private fun PresentedFileRow(
    item: PresentFilesActivityPayload.PresentedFileItem,
    rowShape: androidx.compose.ui.graphics.Shape,
    rowFill: Color,
    rowBorder: Color,
    dark: Boolean,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val openImagePreview = LocalOpenChatImagePreview.current
    val colors = MiuixTheme.colorScheme
    var menuExpanded by remember { mutableStateOf(false) }

    val primaryActionLabel = when {
        item.extension == "apk" -> "安装应用"
        item.isImage -> "全屏预览"
        item.extension == "html" || item.extension == "htm" -> "打开预览"
        else -> "打开文件"
    }

    fun openFile() {
        TouchHaptics.click(view)
        if (item.isImage) {
            openImagePreview(item.resolvedPath)
            return
        }
        scope.launch {
            try {
                openStagedChatFile(context, item.resolvedPath)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    "无法打开文件：${e.message ?: "没有可处理此文件的应用"}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    fun shareFile() {
        TouchHaptics.click(view)
        scope.launch {
            try {
                shareStagedChatFile(context, item.resolvedPath)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    "分享失败：${e.message ?: "无法读取文件"}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    fun copyPath() {
        TouchHaptics.click(view)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("file_path", item.resolvedPath))
        Toast.makeText(context, "已复制路径", Toast.LENGTH_SHORT).show()
    }

    val sizeLabel = remember(item.sizeBytes) { formatDeliverableFileSize(item.sizeBytes) }
    val subtitle = remember(item.description, sizeLabel, item.requestedPath) {
        when {
            item.description.isNotBlank() && sizeLabel.isNotBlank() -> "${item.description} · $sizeLabel"
            item.description.isNotBlank() -> item.description
            sizeLabel.isNotBlank() -> sizeLabel
            else -> item.requestedPath
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(rowShape)
            .background(rowFill, rowShape)
            .border(0.5.dp, rowBorder, rowShape)
            .clickable(
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = ::openFile,
            )
            .padding(start = 8.dp, top = 6.dp, end = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PresentedFileIconBadge(
            item = item,
            dark = dark,
        )

        Spacer(modifier = Modifier.width(8.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.fileName,
                style = MiuixTheme.textStyles.body2.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                ),
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 11.sp, lineHeight = 14.sp),
                color = colors.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(modifier = Modifier.width(2.dp))

        Box {
            Box(
                modifier = Modifier
                    .size(width = 30.dp, height = 36.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .clickable(
                        role = Role.Button,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        TouchHaptics.click(view)
                        menuExpanded = true
                    }
                    .semantics { contentDescription = "更多文件操作" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreHoriz,
                    contentDescription = null,
                    tint = colors.onSurfaceVariantSummary,
                    modifier = Modifier.size(18.dp),
                )
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text(primaryActionLabel, style = MiuixTheme.textStyles.body2) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        openFile()
                    },
                )
                DropdownMenuItem(
                    text = { Text("分享文件", style = MiuixTheme.textStyles.body2) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        shareFile()
                    },
                )
                DropdownMenuItem(
                    text = { Text("复制路径", style = MiuixTheme.textStyles.body2) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        copyPath()
                    },
                )
            }
        }
    }
}

@Composable
private fun PresentedFileIconBadge(
    item: PresentFilesActivityPayload.PresentedFileItem,
    dark: Boolean,
) {
    val context = LocalContext.current
    val badgeShape = RoundedCornerShape(8.dp)

    if (item.isImage) {
        var thumb by remember(item.resolvedPath) { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(item.resolvedPath) {
            thumb = withContext(Dispatchers.IO) {
                ChatImageBytes.load(context, item.resolvedPath)?.bitmap
            }
        }
        val bitmap = thumb
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = item.fileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(34.dp)
                    .clip(badgeShape)
                    .border(
                        0.5.dp,
                        if (dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f),
                        badgeShape,
                    ),
            )
            return
        }
    }

    val (label, accent) = fileBadgeSpec(item.extension, dark)
    val boxBg = if (dark) accent.copy(alpha = 0.16f) else accent.copy(alpha = 0.10f)
    val boxBorder = if (dark) accent.copy(alpha = 0.28f) else accent.copy(alpha = 0.18f)

    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(badgeShape)
            .background(boxBg, badgeShape)
            .border(0.6.dp, boxBorder, badgeShape),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .border(1.dp, accent.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.footnote2.copy(
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.2.sp,
                    ),
                    color = accent,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun fileBadgeSpec(extension: String, dark: Boolean): Pair<String, Color> = when (extension.lowercase()) {
    "apk" -> "APK" to if (dark) Color(0xFF4ADE80) else Color(0xFF15803D)
    "html", "htm" -> "HTML" to if (dark) Color(0xFF60A5FA) else Color(0xFF1D4ED8)
    "zip", "tar", "gz", "7z", "rar" -> "ZIP" to if (dark) Color(0xFFCBD5E1) else Color(0xFF475569)
    "pdf" -> "PDF" to if (dark) Color(0xFFF87171) else Color(0xFFDC2626)
    "md", "txt", "log" -> "MD" to if (dark) Color(0xFFC084FC) else Color(0xFF7E22CE)
    "json", "xml", "yml", "yaml" -> "DATA" to if (dark) Color(0xFFFBBF24) else Color(0xFFB45309)
    "png", "jpg", "jpeg", "webp", "gif" -> "IMG" to if (dark) Color(0xFF22D3EE) else Color(0xFF0891B2)
    "doc", "docx" -> "DOC" to if (dark) Color(0xFF60A5FA) else Color(0xFF2563EB)
    "xls", "xlsx", "csv" -> "XLS" to if (dark) Color(0xFF34D399) else Color(0xFF059669)
    "ppt", "pptx" -> "PPT" to if (dark) Color(0xFFFB923C) else Color(0xFFEA580C)
    else -> (extension.uppercase().take(4).ifBlank { "FILE" }) to
        if (dark) Color(0xFF94A3B8) else Color(0xFF475569)
}

/** 复刻 DSH Go 交付卡片标题的极简 3D 立方体线框图标。 */
@Composable
private fun DeliverableCubeIcon(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val top = Offset(w * 0.50f, h * 0.10f)
        val topRight = Offset(w * 0.88f, h * 0.30f)
        val bottomRight = Offset(w * 0.88f, h * 0.72f)
        val bottom = Offset(w * 0.50f, h * 0.90f)
        val bottomLeft = Offset(w * 0.12f, h * 0.72f)
        val topLeft = Offset(w * 0.12f, h * 0.30f)
        val center = Offset(w * 0.50f, h * 0.50f)

        val outline = Path().apply {
            moveTo(top.x, top.y)
            lineTo(topRight.x, topRight.y)
            lineTo(bottomRight.x, bottomRight.y)
            lineTo(bottom.x, bottom.y)
            lineTo(bottomLeft.x, bottomLeft.y)
            lineTo(topLeft.x, topLeft.y)
            close()
        }
        drawPath(outline, color = color, style = stroke)
        drawLine(color = color, start = topLeft, end = center, strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color = color, start = topRight, end = center, strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color = color, start = center, end = bottom, strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
}
