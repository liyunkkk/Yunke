package io.github.mangi.eta.ui.components

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.mikepenz.markdown.utils.getUnescapedTextInNode
import io.github.mangi.eta.agent.media.AgentChatImageCache
import io.github.mangi.eta.agent.media.AgentVideoCodec
import io.github.mangi.eta.agent.media.MAX_AGENT_IMAGE_BYTES
import io.github.mangi.eta.agent.model.AgentHttpClient
import io.github.mangi.eta.agent.terminal.LinuxGuestPathResolver
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import okhttp3.Request
import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser

internal class LoadedChatImage(
    val bytes: ByteArray,
    val mimeType: String,
    val bitmap: ImageBitmap,
)

internal class ChatImagePayload(
    val bytes: ByteArray,
    val mimeType: String,
)

internal object ChatImageBytes {
    private const val DISPLAY_MAX_EDGE = 4096
    private const val CONNECT_TIMEOUT_MS = 8_000L
    private const val READ_TIMEOUT_MS = 20_000L

    private val httpClient by lazy {
        AgentHttpClient.client.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
    }

    fun load(context: Context, source: String): LoadedChatImage? {
        val payload = readBytes(context, source.trim()) ?: return null
        val bitmap = decodeDisplayBitmap(payload.bytes, DISPLAY_MAX_EDGE) ?: return null
        return LoadedChatImage(
            bytes = payload.bytes,
            mimeType = payload.mimeType,
            bitmap = bitmap,
        )
    }

    internal fun readBytes(context: Context, source: String): ChatImagePayload? {
        if (source.isBlank()) return null
        return when {
            source.startsWith("data:image/", ignoreCase = true) -> {
                val bytes = AgentChatImageCache.decodeImageBytes(source) ?: return null
                if (bytes.isEmpty() || bytes.size > MAX_AGENT_IMAGE_BYTES) return null
                ChatImagePayload(bytes, chatImageMimeType(source))
            }
            source.startsWith("http://", ignoreCase = true) ||
                source.startsWith("https://", ignoreCase = true) -> download(source)
            source.startsWith("content://", ignoreCase = true) -> {
                readUri(context, Uri.parse(source))
            }
            else -> {
                resolveLocalChatImagePath(context, source)?.let(::readFile)
            }
        }
    }

    private fun download(url: String): ChatImagePayload? = runCatching {
        val request = Request.Builder().url(url).get().build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val declared = response.body.contentLength()
            if (declared > MAX_AGENT_IMAGE_BYTES) return@use null
            val bytes = readBounded(response.body.byteStream()) ?: return@use null
            val mime = response.header("Content-Type")
                ?.substringBefore(";")
                ?.trim()
                ?.takeIf { it.startsWith("image/", ignoreCase = true) }
                ?: sniffMimeType(bytes)
            ChatImagePayload(bytes, mime)
        }
    }.getOrNull()

    private fun readUri(context: Context, uri: Uri): ChatImagePayload? {
        val mime = context.contentResolver.getType(uri)
            ?.takeIf { it.startsWith("image/", ignoreCase = true) }
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.let(::readBounded)
        }.getOrNull() ?: return null
        if (bytes.isEmpty() || bytes.size > MAX_AGENT_IMAGE_BYTES) return null
        return ChatImagePayload(bytes, mime ?: sniffMimeType(bytes))
    }

    private fun readFile(path: String): ChatImagePayload? {
        val file = File(path)
        if (!file.isFile) return null
        if (file.length() <= 0L || file.length() > MAX_AGENT_IMAGE_BYTES) return null
        val bytes = runCatching { readBounded(file.inputStream()) }.getOrNull() ?: return null
        if (bytes.isEmpty()) return null
        return ChatImagePayload(bytes, sniffMimeType(bytes))
    }

    private fun readBounded(stream: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0
        stream.use { input ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > MAX_AGENT_IMAGE_BYTES) return null
                out.write(buf, 0, n)
            }
        }
        return out.toByteArray().takeIf { it.isNotEmpty() }
    }
}

internal object ChatImageGallery {
    private const val IMAGE_DIR = "Pictures/Eta"
    private const val VIDEO_DIR = "Movies/Eta"

    fun save(context: Context, bytes: ByteArray, mimeType: String): Uri? {
        if (bytes.isEmpty()) return null
        val mime = mimeType.ifBlank { sniffMimeType(bytes) }
        return writePending(
            context = context,
            collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            displayName = chatImageFileName(mime),
            mimeType = mime,
            relativePath = IMAGE_DIR,
            bytes = bytes,
        )
    }

    fun saveVideo(context: Context, source: String): Uri? {
        val file = AgentVideoCodec.fileFromSource(source) ?: return null
        if (!file.isFile || file.length() <= 0L) return null
        val mime = AgentVideoCodec.sniffFile(file)
            ?: AgentVideoCodec.previewFromFile(file, source)?.mimeType
            ?: "video/mp4"
        return writePending(
            context = context,
            collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            displayName = chatVideoFileName(mime, file.name),
            mimeType = mime,
            relativePath = VIDEO_DIR,
            bytes = file.readBytes(),
        )
    }

    private fun writePending(
        context: Context,
        collection: Uri,
        displayName: String,
        mimeType: String,
        relativePath: String,
        bytes: ByteArray,
    ): Uri? {
        if (bytes.isEmpty()) return null
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(collection, values) ?: return null
        return runCatching {
            resolver.openOutputStream(uri)?.use { output ->
                output.write(bytes)
                output.flush()
            } ?: return@runCatching null
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        }.getOrElse {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }
}

internal fun chatVideoFileName(mimeType: String, displayName: String = ""): String {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    return "Yunke-$stamp.${AgentVideoCodec.extensionForMime(mimeType, displayName)}"
}

internal fun markdownImageDestination(content: String, node: ASTNode): String? {
    val destination = findAstChild(node, MarkdownElementTypes.LINK_DESTINATION)
        ?: findAstChild(node, MarkdownElementTypes.AUTOLINK)
        ?: return null
    return destination.getUnescapedTextInNode(content)
        .trim()
        .trim('<', '>')
        .trim()
        .takeIf { it.isNotBlank() }
}

internal fun collectMarkdownImageNodes(node: ASTNode): List<ASTNode> {
    val out = mutableListOf<ASTNode>()
    fun walk(current: ASTNode) {
        if (current.type == MarkdownElementTypes.IMAGE) {
            out += current
            return
        }
        current.children.forEach(::walk)
    }
    walk(node)
    return out
}


internal fun collectMarkdownImageSources(content: String): List<String> {
    // All Markdown image forms (inline and reference) require this opener.
    if (!content.contains("![")) return emptyList()
    val root = MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(content)
    return collectMarkdownImageNodes(root)
        .mapNotNull { markdownImageDestination(content, it) }
        .filter(::isDirectChatImageSource)
}

internal fun resolveChatImageSource(
    content: String,
    node: ASTNode,
    sourceOverride: String? = null,
): String? {
    sourceOverride?.trim()?.takeIf { it.isNotBlank() }?.let { return it }
    markdownImageDestination(content, node)?.let { return it }
    return content.trim().takeIf(::isDirectChatImageSource)
}

private val LOCAL_IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")

/**
 * 解析 Markdown 或交付卡片里的本地图片路径：
 * 支持 Android 绝对路径、file:// URI、Linux 容器路径（/workspace、/var/minis、minis://）
 * 以及工作区 / 共享存储相对路径（如 Download/EtaWorker/.../preview.png）。
 */
internal fun resolveLocalChatImagePath(context: Context, source: String): String? {
    val trimmed = source.trim().trim('<', '>')
    if (trimmed.isEmpty() || '\u0000' in trimmed) return null

    val workspaceHost = runCatching { LinuxGuestPathResolver.workspaceHostForApp(context) }.getOrNull()
    val allowedRoots = buildList {
        add(File("/storage/emulated/0").canonicalPath)
        add(File("/sdcard").canonicalPath)
        workspaceHost?.let { add(it.canonicalPath) }
        add(context.filesDir.canonicalPath)
        add(context.cacheDir.canonicalPath)
    }.distinct()

    fun accept(candidate: File): String? {
        val canonical = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
        if (!canonical.isFile) return null
        val path = canonical.path
        if (allowedRoots.none { root -> path == root || path.startsWith("$root/") }) return null
        return path
    }

    val decoded = runCatching { URLDecoder.decode(trimmed, StandardCharsets.UTF_8.name()) }.getOrDefault(trimmed)

    when {
        trimmed.startsWith("file://", ignoreCase = true) -> {
            val rawPath = Uri.parse(trimmed).path ?: return null
            accept(File(LinuxGuestPathResolver.resolveForApp(context, rawPath)))?.let { return it }
            return accept(File(rawPath))
        }
        trimmed.startsWith(LinuxGuestPathResolver.MINIS_SCHEME, ignoreCase = true) -> {
            val mapped = LinuxGuestPathResolver.resolveForApp(context, trimmed)
            return accept(File(mapped))
        }
        trimmed.startsWith("/") -> {
            for (candidatePath in listOf(trimmed, decoded).distinct()) {
                accept(File(LinuxGuestPathResolver.resolveForApp(context, candidatePath)))?.let { return it }
                accept(File(candidatePath))?.let { return it }
            }
            return null
        }
        "://" in trimmed -> return null
        else -> {
            // 相对路径：依次尝试工作区、/storage/emulated/0、/sdcard、Download/EtaWorker
            for (rawRel in listOf(trimmed, decoded).distinct()) {
                val rel = rawRel.removePrefix("./").trimStart('/')
                if (rel.isEmpty()) continue
                val bases = buildList {
                    workspaceHost?.let { add(it) }
                    add(File("/storage/emulated/0"))
                    add(File("/sdcard"))
                    add(File("/storage/emulated/0/Download/EtaWorker"))
                }
                for (base in bases) {
                    accept(File(base, rel))?.let { return it }
                }
            }
            return null
        }
    }
}

internal fun isDirectChatImageSource(value: String): Boolean {
    val source = value.trim()
    if (source.isEmpty()) return false
    if (source.startsWith("data:image/", ignoreCase = true) ||
        source.startsWith("http://", ignoreCase = true) ||
        source.startsWith("https://", ignoreCase = true) ||
        source.startsWith("content://", ignoreCase = true) ||
        source.startsWith("file://", ignoreCase = true) ||
        source.startsWith(LinuxGuestPathResolver.MINIS_SCHEME, ignoreCase = true) ||
        (source.startsWith("/") && source.contains('.'))
    ) {
        return true
    }
    if ("://" in source) return false
    val ext = source.substringAfterLast('.', missingDelimiterValue = "").lowercase(Locale.ROOT)
    return ext in LOCAL_IMAGE_EXTENSIONS && !source.contains('\u0000')
}

internal fun chatImageMimeType(source: String): String {
    val trimmed = source.trim()
    if (trimmed.startsWith("data:", ignoreCase = true)) {
        val mime = trimmed.removePrefix("data:").substringBefore(";").trim()
        if (mime.startsWith("image/", ignoreCase = true)) return mime.lowercase(Locale.US)
    }
    return "image/jpeg"
}

internal fun chatImageFileExtension(mimeType: String): String = when (mimeType.lowercase(Locale.US)) {
    "image/png" -> "png"
    "image/webp" -> "webp"
    "image/gif" -> "gif"
    "image/jpeg", "image/jpg" -> "jpg"
    else -> "jpg"
}

internal fun chatImageFileName(mimeType: String): String {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    return "Yunke-$stamp.${chatImageFileExtension(mimeType)}"
}

internal fun sniffMimeType(bytes: ByteArray): String {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    return options.outMimeType?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
}

internal fun decodeDisplayBitmap(
    bytes: ByteArray,
    maxEdge: Int = 4096,
): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    val longest = maxOf(bounds.outWidth, bounds.outHeight)
    while (longest / sample > maxEdge) {
        sample *= 2
    }
    val bitmap = BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        },
    ) ?: return null
    bitmap.density = Bitmap.DENSITY_NONE
    return bitmap.asImageBitmap()
}

private fun findAstChild(node: ASTNode, type: IElementType): ASTNode? {
    if (node.type == type) return node
    node.children.forEach { child ->
        findAstChild(child, type)?.let { return it }
    }
    return null
}
