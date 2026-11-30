package io.github.mangi.eta.ui.markdown

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.UriHandler
import androidx.core.content.FileProvider
import io.github.mangi.eta.agent.device.BoundedFileCopy
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.terminal.LinuxGuestPathResolver
import io.github.mangi.eta.agent.terminal.shellQuote
import io.github.mangi.eta.core.AndroidAgentLogger
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun chatLocalFilePath(link: String): String? {
    val value = link.trim()
    if (value.startsWith("/") && !value.startsWith("//")) return value.takeUnless { '\u0000' in it }
    val uri = Uri.parse(value)
    if (uri.scheme != "file" || !uri.host.isNullOrEmpty() && uri.host != "localhost") return null
    return uri.path?.takeIf { it.startsWith("/") && '\u0000' !in it }
}

internal fun chatFileMime(name: String): String = when (File(name).extension.lowercase()) {
    "apk" -> "application/vnd.android.package-archive"
    "html", "htm" -> "text/html"
    "md", "log", "kt", "py", "json", "yml", "yaml", "xml", "sh" -> "text/plain"
    "zip" -> "application/zip"
    "pdf" -> "application/pdf"
    "png" -> "image/png"
    "jpg", "jpeg" -> "image/jpeg"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(File(name).extension.lowercase()) ?: "application/octet-stream"
}

/**
 * 解析对话链接或交付卡片指向的宿主文件：支持绝对路径、/workspace、/var/minis、minis://、file://
 * 以及共享存储 / 工作区相对路径（例如 Download/EtaWorker/...）。
 */
internal fun resolveDeliverableFile(context: Context, requested: String): File? {
    val trimmed = requested.trim().trim('<', '>')
    if (trimmed.isEmpty() || '\u0000' in trimmed) return null

    val workspaceHost = runCatching { LinuxGuestPathResolver.workspaceHostForApp(context) }.getOrNull()
    val allowedRoots = buildList {
        add(File("/storage/emulated/0").canonicalPath)
        add(File("/sdcard").canonicalPath)
        workspaceHost?.let { add(it.canonicalPath) }
        add(context.filesDir.canonicalPath)
    }.distinct()

    fun accept(candidate: File): File? {
        val canonical = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
        val path = canonical.path
        if (allowedRoots.none { root -> path == root || path.startsWith("$root/") }) return null
        return canonical.takeIf { it.isFile }
    }

    val decoded = runCatching {
        java.net.URLDecoder.decode(trimmed, java.nio.charset.StandardCharsets.UTF_8.name())
    }.getOrDefault(trimmed)

    if (trimmed.startsWith("file://", ignoreCase = true)) {
        val rawPath = Uri.parse(trimmed).path ?: return null
        accept(File(LinuxGuestPathResolver.resolveForApp(context, rawPath)))?.let { return it }
        return accept(File(rawPath))
    }
    if (trimmed.startsWith(LinuxGuestPathResolver.MINIS_SCHEME, ignoreCase = true)) {
        return accept(File(LinuxGuestPathResolver.resolveForApp(context, trimmed)))
    }
    if (trimmed.startsWith("/")) {
        for (p in listOf(trimmed, decoded).distinct()) {
            accept(File(LinuxGuestPathResolver.resolveForApp(context, p)))?.let { return it }
            accept(File(p))?.let { return it }
        }
        return null
    }
    if ("://" in trimmed) return null

    val bases = buildList {
        workspaceHost?.let { add(it) }
        add(File("/storage/emulated/0"))
        add(File("/sdcard"))
        add(File("/storage/emulated/0/Download/EtaWorker"))
    }
    for (rawRel in listOf(trimmed, decoded).distinct()) {
        val rel = rawRel.removePrefix("./").trimStart('/')
        if (rel.isEmpty()) continue
        for (base in bases) {
            accept(File(base, rel))?.let { return it }
        }
    }
    return null
}

/** 用系统应用打开或安装交付文件（APK 直接唤起系统安装器，HTML/PDF/ZIP 交由对应查看器）。 */
internal suspend fun openStagedChatFile(context: Context, requestedPath: String) {
    val file = withContext(Dispatchers.IO) { stageChatFile(context, requestedPath) }
    val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    context.startActivity(Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(contentUri, chatFileMime(file.name))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        clipData = android.content.ClipData.newRawUri(file.name, contentUri)
    })
}

/** 通过系统分享面板分享交付文件。 */
internal suspend fun shareStagedChatFile(context: Context, requestedPath: String) {
    val file = withContext(Dispatchers.IO) { stageChatFile(context, requestedPath) }
    val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val mime = chatFileMime(file.name)
    val share = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, contentUri)
        putExtra(Intent.EXTRA_TITLE, file.name)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = android.content.ClipData.newRawUri(file.name, contentUri)
    }
    context.startActivity(Intent.createChooser(share, "分享 ${file.name}").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    })
}

/** Share a bounded snapshot, never grant access to a broad external-storage provider root. */
internal fun stageChatFile(context: Context, requested: String): File {
    val resolved = resolveDeliverableFile(context, requested)
    val mapped = resolved?.path ?: LinuxGuestPathResolver.resolveForApp(context, requested)
    val source = File(mapped).canonicalFile
    val roots = listOf(File("/storage/emulated/0"), File("/sdcard"), LinuxGuestPathResolver.workspaceHostForApp(context), context.filesDir)
        .map { it.canonicalPath }
        .distinct()
    require(roots.any { source.path.startsWith("$it/") }) { "此链接不在共享存储或工作区内" }
    val directory = File(context.cacheDir, "chat-files").apply { mkdirs() }
    val folder = File(directory, java.util.UUID.randomUUID().toString()).apply { mkdirs() }
    val destination = File(folder, source.name)
    try {
        if (source.isFile && source.canRead()) {
            source.inputStream().use { input -> destination.outputStream().use { BoundedFileCopy.copy(input, it, MAX_CHAT_FILE_BYTES) } }
        } else {
            check(RootAccess.isGranted) { "文件不存在或没有读取权限" }
            // Resolve symlinks in the same privileged context that reads the file.
            val cases = roots.joinToString("|") { shellQuote("$it/") + "*" }
            val command = "p=\$(realpath -- ${shellQuote(source.path)}) || exit 1; " +
                "case \"\$p\" in $cases) ;; *) exit 1;; esac; " +
                "[ -f \"\$p\" ] && [ \$(stat -c %s -- \"\$p\") -le $MAX_CHAT_FILE_BYTES ] || exit 1; " +
                "head -c ${MAX_CHAT_FILE_BYTES + 1} -- \"\$p\" > ${shellQuote(destination.path)}"
            check(destination.createNewFile()) { "无法创建文件副本" }
            BoundedRootCommandExecutor(AndroidAgentLogger).use { root ->
                check(root.execute(command, timeoutMillis = 15_000, maxOutputBytes = 1024).ok) { "文件不存在、无法读取或超过 512 MB" }
            }
            check(destination.length() <= MAX_CHAT_FILE_BYTES) { "文件超过 512 MB" }
        }
        return destination
    } catch (e: Exception) {
        destination.delete()
        folder.delete()
        throw e
    }
}

@Composable
internal fun rememberChatUriHandler(parent: UriHandler): UriHandler {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(context, parent, scope) {
        object : UriHandler {
            override fun openUri(uri: String) {
                scope.launch {
                    try {
                        val path = chatLocalFilePath(uri)
                        if (path == null) {
                            require(Uri.parse(uri).scheme !in listOf(null, "file")) { "不支持此文件链接" }
                            parent.openUri(uri)
                        } else {
                            val file = withContext(Dispatchers.IO) { stageChatFile(context, path) }
                            val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(contentUri, chatFileMime(file.name))
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                clipData = android.content.ClipData.newRawUri(file.name, contentUri)
                            })
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (e: Exception) {
                        Toast.makeText(context, "无法打开链接：${e.message ?: "没有可处理此文件的应用"}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }
}

private const val MAX_CHAT_FILE_BYTES = 512L * 1024 * 1024
