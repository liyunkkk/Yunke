package io.github.mangi.eta.agent.deliverable

import io.github.mangi.eta.agent.model.AgentToolSchema
import org.json.JSONArray
import org.json.JSONObject

/**
 * 最终交付文件卡片声明工具（对标 DSH Go `present`）：
 * 模型生成 APK、交互 HTML 预览、文档、压缩包或预览图后调用，聊天流将以独立文件卡片展示，
 * 供用户一键打开、安装、预览或分享。
 */
internal object PresentFilesToolCatalog {
    const val TOOL_NAME = "present_files"

    val names: Set<String> = setOf(TOOL_NAME)

    fun appendTo(target: JSONArray) {
        val fileItemSchema = JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject()
                    .put(
                        "path",
                        JSONObject()
                            .put("type", "string")
                            .put(
                                "description",
                                "已存在的常规文件路径（支持 /sdcard/...、/workspace/...、minis:// 或相对路径）。",
                            ),
                    )
                    .put(
                        "description",
                        JSONObject()
                            .put("type", "string")
                            .put("description", "面向用户的一句话文件说明（可选，建议简洁明了）。"),
                    ),
            )
            .put("required", JSONArray(listOf("path")))

        val properties = JSONObject()
            .put(
                "files",
                JSONObject()
                    .put("type", "array")
                    .put("minItems", 1)
                    .put("maxItems", PresentFilesActivityPayload.MAX_PRESENTED_FILES)
                    .put("items", fileItemSchema)
                    .put("description", "要向用户以独立交付卡片展示的最终文件列表（通常 1～4 个，最多 8 个）。"),
            )

        target.put(
            AgentToolSchema.function(
                name = TOOL_NAME,
                description = "将已生成的本地文件（如 APK 安装包、交互 HTML 预览页、PDF/Markdown 文档、压缩包、高分辨率预览图等）声明为最终交付物，以独立文件卡片直接展示在聊天界面中，供用户一键预览、安装或分享。文件必须已存在；仅交付最终成品，避免提交中间临时文件。",
                parameters = JSONObject()
                    .put("type", "object")
                    .put("properties", properties)
                    .put("required", JSONArray(listOf("files"))),
            ),
        )
    }
}
