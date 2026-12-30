package io.github.mangi.eta.agent.tool

import android.content.Context
import android.net.Uri
import io.github.mangi.eta.agent.device.BoundedRootCommandExecutor
import io.github.mangi.eta.agent.device.BoundedFileCopy
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.media.AgentChatImageCache
import io.github.mangi.eta.agent.media.AgentImageCodec
import io.github.mangi.eta.agent.media.AgentVideoCodec
import io.github.mangi.eta.agent.media.MAX_AGENT_IMAGE_BYTES
import io.github.mangi.eta.agent.media.MAX_AGENT_VIDEO_BYTES
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.agent.terminal.LinuxGuestPathResolver
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import org.json.JSONObject

/** 读取用户已明确指定的图片或视频；视频抽取封面帧作为视觉附件。 */
internal class AgentImageTools(
    private val context: Context,
    private val root: BoundedRootCommandExecutor,
    private val rootAvailable: () -> Boolean = { RootAccess.isGranted },
    private val resolveGuestPath: (String) -> String = { LinuxGuestPathResolver.resolveForApp(context, it) },
    private val chatImages: AgentChatImageCache = AgentChatImageCache(context),
    /** 当前 run 所属会话。附件别名只在这个会话的附件目录里解析，空值时别名不可用。 */
    private val conversationId: String = "",
) {
    fun readImage(args: JSONObject): AgentModelClient.ToolResult {
        val requested = args.getString("path").removePrefix("file://")
        val mapped = resolveGuestPath(requested)
        if (chatImages.isOtherConversationAttachment(mapped, conversationId) ||
            chatImages.isOtherConversationAttachment(requested, conversationId)) {
            return sensitive(error(
                "IMAGE_OTHER_CONVERSATION",
                "这是其它会话的聊天附件，不能在当前会话读取；请使用当前用户消息里给出的附件路径",
            ))
        }
        val source = resolveExistingImagePath(mapped, requested)
        val sourceKind = when {
            source.startsWith("content://") && !source.contains('\u0000') -> ImageSourceKind.ContentUri
            source.startsWith("/") && !source.contains('\u0000') -> ImageSourceKind.File
            else -> return sensitive(error("IMAGE_PATH_DENIED", "图片或视频路径必须是绝对路径、file URI 或已授权的 content URI"))
        }
        val looksVideo = looksLikeVideo(source, sourceKind)
        val maxBytes = if (looksVideo) MAX_AGENT_VIDEO_BYTES.toLong() else MAX_AGENT_IMAGE_BYTES.toLong()
        val temporaryFile = runCatching {
            File.createTempFile("eta-read-image-", ".img", imageCacheDirectory())
        }.getOrElse {
            return sensitive(error("IMAGE_TEMPORARY_FILE_FAILED", "无法创建图片临时文件"))
        }
        return try {
            val staged = copyAsApp(source, sourceKind, temporaryFile, maxBytes)
            if (!staged) {
                stageWithRoot(source, sourceKind, temporaryFile, maxBytes)?.let { failure ->
                    return sensitive(failure)
                }
            }
            val sniffedVideo = AgentVideoCodec.sniffFile(temporaryFile) != null
            val video = AgentVideoCodec.previewFromFile(temporaryFile, source)
                ?.takeIf { looksVideo || sniffedVideo }
            if (video != null) {
                val payload = JSONObject()
                    .put("ok", true)
                    .put("tool", "read_image")
                    .put("path", source)
                    .put("kind", "video")
                    .put("mime", video.mimeType)
                    .put("duration_ms", video.durationMs)
                    .put("image_attached", true)
                    .put("note", "已抽取视频封面帧作为视觉输入")
                video.width?.let { payload.put("width", it) }
                video.height?.let { payload.put("height", it) }
                return sensitive(content = payload.toString(), images = listOf(video.thumbnail))
            }
            if (looksVideo || sniffedVideo) {
                return sensitive(error("VIDEO_FRAME_FAILED", "已找到视频，但无法抽取封面帧"))
            }
            val image = AgentImageCodec.fromToolFile(
                file = temporaryFile,
                source = "tool_read_image",
            ) ?: return sensitive(error("IMAGE_UNSUPPORTED", "文件不是可识别的图片或视频"))
            sensitive(
                content = JSONObject()
                    .put("ok", true)
                    .put("tool", "read_image")
                    .put("path", source)
                    .put("kind", "image")
                    .put("image_attached", true)
                    .toString(),
                images = listOf(image),
            )
        } catch (_: BoundedFileCopy.TooLargeException) {
            sensitive(error("IMAGE_TOO_LARGE", "文件超过大小限制"))
        } finally {
            temporaryFile.delete()
        }
    }

    private fun resolveExistingImagePath(mapped: String, requested: String): String {
        if (isReadableLocalFile(mapped)) return mapped
        chatImages.resolveReadableFile(mapped, conversationId)?.let { return it.absolutePath }
        if (requested != mapped) {
            chatImages.resolveReadableFile(requested, conversationId)?.let { return it.absolutePath }
        }
        return mapped
    }

    private fun isReadableLocalFile(path: String): Boolean {
        if (!path.startsWith("/") || path.contains('\u0000')) return false
        val file = File(path)
        return file.isFile && file.canRead()
    }

    private fun looksLikeVideo(source: String, sourceKind: ImageSourceKind): Boolean {
        if (AgentVideoCodec.isVideoSource(source)) return true
        if (sourceKind != ImageSourceKind.ContentUri) return false
        val mime = runCatching { context.contentResolver.getType(Uri.parse(source)) }.getOrNull().orEmpty()
        return AgentVideoCodec.isVideoMime(mime)
    }

    private fun copyAsApp(
        source: String,
        sourceKind: ImageSourceKind,
        destination: File,
        maxBytes: Long,
    ): Boolean = try {
        val input = when (sourceKind) {
            ImageSourceKind.File -> File(source).takeIf { it.isFile && it.canRead() }?.inputStream()
            ImageSourceKind.ContentUri -> context.contentResolver.openInputStream(Uri.parse(source))
        }
        if (input == null) {
            false
        } else {
            input.use { sourceStream ->
                destination.outputStream().use { target ->
                    BoundedFileCopy.copy(sourceStream, target, maxBytes)
                }
            }
            true
        }
    } catch (tooLarge: BoundedFileCopy.TooLargeException) {
        throw tooLarge
    } catch (interrupted: InterruptedIOException) {
        throw interrupted
    } catch (_: SecurityException) {
        false
    } catch (_: IOException) {
        false
    }

    private fun stageWithRoot(
        source: String,
        sourceKind: ImageSourceKind,
        temporaryFile: File,
        maxBytes: Long,
    ): String? {
        if (!rootAvailable()) {
            return error("IMAGE_ACCESS_DENIED", "YUNKe 无法读取此文件；请先通过文件选择器导入或授予读取权限")
        }
        if (sourceKind == ImageSourceKind.File) {
            // Android /system/bin/sh (mksh) 的 [ -le ] 为 32 位有符号整数，源文件 >2 GiB 时
            // stat 字节数会回绕成负数误判未超限；只在 shell 取字节数，Kotlin 侧按 64 位 Long 校验。
            val probe = root.execute(
                imageProbeCommand(source),
                timeoutMillis = READ_TIMEOUT_MS,
                maxOutputBytes = 8 * 1024,
            )
            if (!probe.ok) return copyFailure(probe)
            val sourceBytes = probe.stdout.trim().toLongOrNull()?.takeIf { it >= 0L }
                ?: return error("IMAGE_STAGE_FAILED", "Root 无法读取文件大小")
            if (sourceBytes > maxBytes) throw BoundedFileCopy.TooLargeException()
        }
        val copyResult = root.execute(
            imageCopyCommand(source, sourceKind, temporaryFile, maxBytes),
            timeoutMillis = READ_TIMEOUT_MS,
            maxOutputBytes = 8 * 1024,
        )
        if (isRootAccessFailure(copyResult)) return copyFailure(copyResult)
        if (temporaryFile.length() > maxBytes) throw BoundedFileCopy.TooLargeException()
        return if (copyResult.ok) null else copyFailure(copyResult)
    }

    internal fun imageProbeCommand(source: String): String {
        val quoted = shellQuote(source)
        return "[ -f $quoted ] || exit 21; stat -c %s -- $quoted || exit 23"
    }

    internal fun imageCopyCommand(
        source: String,
        sourceKind: ImageSourceKind,
        destination: File,
        maxBytes: Long,
    ): String = when (sourceKind) {
        ImageSourceKind.File ->
            "cp -- ${shellQuote(source)} ${shellQuote(destination.absolutePath)} || exit 23"
        // pipefail 防止 content read 失败被 head -c 的 0 退出码吞掉；超限由 Kotlin 侧按暂存文件长度判定。
        ImageSourceKind.ContentUri -> "set -o pipefail 2>/dev/null; " +
            "content read --uri ${shellQuote(source)} 2>/dev/null | " +
            "head -c ${maxBytes + 1L} > ${shellQuote(destination.absolutePath)} || exit 23"
    }

    private fun imageCacheDirectory(): File =
        context.externalCacheDir
            ?.takeIf { it.isDirectory || it.mkdirs() }
            ?: context.cacheDir

    private fun isRootAccessFailure(result: BoundedRootCommandExecutor.Result): Boolean =
        result.errorCode == "ROOT_REQUIRED" || result.errorCode == "ROOT_UNAVAILABLE"

    private fun copyFailure(result: BoundedRootCommandExecutor.Result): String = when {
        isRootAccessFailure(result) ->
            error("IMAGE_ACCESS_DENIED", "YUNKe 无法读取此文件；请先通过文件选择器导入或授予读取权限")
        result.exitCode == 21 -> error("IMAGE_SOURCE_UNAVAILABLE", "图片源文件不存在或当前不可读")
        result.exitCode == 23 -> error("IMAGE_STAGE_FAILED", "Root 无法将文件复制到 YUNKe 临时缓存")
        result.timedOut -> error("IMAGE_STAGE_TIMEOUT", "读取文件超时")
        else -> error("IMAGE_UNAVAILABLE", "图片或视频读取失败")
    }

    private fun error(code: String, message: String): String =
        JSONObject().put("ok", false).put("code", code).put("message", message).toString()

    private fun sensitive(
        content: String,
        images: List<AgentModelClient.ModelImage> = emptyList(),
    ) = AgentModelClient.ToolResult(content = content, images = images, sensitive = true)

    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    internal enum class ImageSourceKind {
        File,
        ContentUri,
    }

    private companion object {
        const val READ_TIMEOUT_MS = 15_000L
    }
}
