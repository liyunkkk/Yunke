package io.github.mangi.eta.agent.deliverable

import android.content.Context
import io.github.mangi.eta.agent.model.AgentModelClient
import io.github.mangi.eta.ui.markdown.chatFileMime
import io.github.mangi.eta.ui.markdown.resolveDeliverableFile
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * 执行 `present_files` 工具：解析并校验待交付文件路径（支持 /sdcard、/workspace、minis:// 与相对路径），
 * 收集真实文件名、大小与 MIME 类型，写入结构化 `PresentFilesActivityPayload` 供聊天流渲染独立交付卡片。
 */
internal class PresentFilesToolExecutor(
    private val context: Context,
) {
    fun execute(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        val args = runCatching { JSONObject(call.argumentsJson) }.getOrNull()
            ?: return failure("INVALID_ARGUMENTS", "参数不是合法的 JSON 对象")
        val filesArray = args.optJSONArray("files")
            ?: return failure("MISSING_FILES", "缺少 files 文件列表参数")
        if (filesArray.length() == 0) {
            return failure("EMPTY_FILES", "files 列表不能为空")
        }

        val presented = ArrayList<PresentFilesActivityPayload.PresentedFileItem>()
        val missing = ArrayList<String>()
        val limit = filesArray.length().coerceAtMost(PresentFilesActivityPayload.MAX_PRESENTED_FILES)

        for (i in 0 until limit) {
            val item = filesArray.optJSONObject(i) ?: continue
            val rawPath = item.optString("path").trim()
            if (rawPath.isEmpty()) continue
            val description = item.optString("description").trim().take(240)
            val resolved: File? = resolveDeliverableFile(context, rawPath)
            if (resolved == null || !resolved.isFile) {
                missing += rawPath
                continue
            }
            val fileName = resolved.name.ifBlank { rawPath }
            val ext = resolved.extension.lowercase()
            val mime = chatFileMime(fileName)
            presented += PresentFilesActivityPayload.PresentedFileItem(
                requestedPath = rawPath,
                resolvedPath = resolved.path,
                fileName = fileName,
                extension = ext,
                mimeType = mime,
                sizeBytes = resolved.length().coerceAtLeast(0L),
                description = description,
                isImage = ext in PresentFilesActivityPayload.IMAGE_EXTENSIONS,
            )
        }

        if (presented.isEmpty()) {
            val detail = if (missing.isNotEmpty()) {
                "以下交付文件不存在或不在可访问目录内：${missing.joinToString(", ")}"
            } else {
                "没有找到有效的可交付文件"
            }
            return failure("FILE_NOT_FOUND", detail)
        }

        val payload = PresentFilesActivityPayload(files = presented)
        val resultFiles = JSONArray().apply {
            presented.forEach { file ->
                put(
                    JSONObject()
                        .put("path", file.resolvedPath)
                        .put("name", file.fileName)
                        .put("size_bytes", file.sizeBytes)
                        .put("mime_type", file.mimeType)
                        .put("description", file.description),
                )
            }
        }
        val contentJson = JSONObject()
            .put("ok", true)
            .put("count", presented.size)
            .put("files", resultFiles)
            .apply {
                if (missing.isNotEmpty()) {
                    put("skipped_missing", JSONArray(missing))
                }
            }
        return AgentModelClient.ToolResult(
            content = contentJson.toString(),
            command = payload.encode(),
        )
    }

    private fun failure(code: String, message: String): AgentModelClient.ToolResult =
        AgentModelClient.ToolResult(
            content = JSONObject()
                .put("ok", false)
                .put("code", code)
                .put("message", message)
                .toString(),
            command = PresentFilesActivityPayload(errorMessage = message).encode(),
        )
}
