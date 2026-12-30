package io.github.mangi.eta.agent.deliverable

import androidx.compose.runtime.Immutable
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.json.JSONObject

/**
 * 通过既有的 `ToolActivityMessageUi.command` / `AgentEvent.ToolFinished.command` 通道传输的
 * 交付文件卡片负载：零协议破坏、零数据库迁移，完整支持实时流、历史恢复与归档回放。
 */
@Immutable
@Serializable
internal data class PresentFilesActivityPayload(
    val version: Int = VERSION,
    val files: List<PresentedFileItem> = emptyList(),
    val errorMessage: String? = null,
) {
    @Immutable
    @Serializable
    data class PresentedFileItem(
        val requestedPath: String,
        val resolvedPath: String,
        val fileName: String,
        val extension: String = "",
        val mimeType: String = "application/octet-stream",
        val sizeBytes: Long = 0L,
        val description: String = "",
        val isImage: Boolean = false,
    )

    fun encode(): String = json.encodeToString(this)

    companion object {
        const val VERSION = 1
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        fun decode(raw: String?): PresentFilesActivityPayload? {
            if (raw.isNullOrBlank()) return null
            val trimmed = raw.trim()
            if (!trimmed.startsWith("{")) return null
            return runCatching {
                json.decodeFromString<PresentFilesActivityPayload>(trimmed)
            }.getOrNull()
        }

        fun initialFromArguments(argumentsJson: String): PresentFilesActivityPayload? =
            runCatching {
                val args = JSONObject(argumentsJson)
                val array = args.optJSONArray("files") ?: return@runCatching null
                val previewItems = buildList {
                    for (i in 0 until array.length().coerceAtMost(MAX_PRESENTED_FILES)) {
                        val obj = array.optJSONObject(i) ?: continue
                        val path = obj.optString("path").trim()
                        if (path.isEmpty()) continue
                        val name = File(path).name.ifBlank { path }
                        val ext = File(name).extension.lowercase()
                        add(
                            PresentedFileItem(
                                requestedPath = path,
                                resolvedPath = path,
                                fileName = name,
                                extension = ext,
                                description = obj.optString("description").trim().take(240),
                                isImage = ext in IMAGE_EXTENSIONS,
                            ),
                        )
                    }
                }
                PresentFilesActivityPayload(files = previewItems)
            }.getOrNull()

        const val MAX_PRESENTED_FILES = 8
        internal val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
    }
}

internal fun formatDeliverableFileSize(bytes: Long): String {
    if (bytes <= 0L) return ""
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(java.util.Locale.US, "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(java.util.Locale.US, "%.2f MB", bytes / mb)
        bytes >= kb -> String.format(java.util.Locale.US, "%.1f KB", bytes / kb)
        else -> "$bytes B"
    }
}
