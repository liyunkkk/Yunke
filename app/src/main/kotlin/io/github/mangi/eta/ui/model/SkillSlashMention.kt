package io.github.mangi.eta.ui.model

import io.github.mangi.eta.agent.skill.SkillIndexEntry

internal data class SkillSlashQuery(
    val start: Int,
    val query: String,
)

internal object SkillSlashMention {
    private val idPattern = Regex("/skill:([A-Za-z0-9._-]+)")

    /**
     * 触发检测（最小守卫版）：半角 / 与全角 ／ 均可触发，但斜杠前须为空白或行首，
     * 查询串不得含空白、斜杠或冒号（skill: 前缀除外），避免 URL、路径、邮箱等场景误触发。
     */
    fun queryAtCursor(text: String, cursor: Int): SkillSlashQuery? {
        val end = cursor.coerceIn(0, text.length)
        if (end == 0) return null
        val start = maxOf(text.lastIndexOf('/', end - 1), text.lastIndexOf('／', end - 1))
        if (start < 0 || (start > 0 && !text[start - 1].isWhitespace())) return null
        val query = text.substring(start + 1, end)
        if (query.any { it.isWhitespace() || it == '/' || it == '／' }) return null
        val body = query.removePrefix("skill:")
        if (body.contains(':')) return null
        if (body.any { !it.isLetterOrDigit() && it != '.' && it != '_' && it != '-' }) return null
        return SkillSlashQuery(start, body)
    }

    fun selectedIds(text: String): Set<String> =
        idPattern.findAll(text).map { it.groupValues[1] }.toSet()

    fun candidates(skills: List<SkillIndexEntry>, query: String, selectedIds: Set<String>): List<SkillIndexEntry> {
        val normalized = query.trim().lowercase()
        val available = skills.filter { it.id !in selectedIds }
        if (normalized.isBlank()) {
            return available
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                .take(20)
        }
        return available
            .mapNotNull { skill ->
                val score = SlashFuzzy.score(normalized, listOf(skill.id, skill.name, skill.description))
                    ?: return@mapNotNull null
                skill to score
            }
            .sortedWith(
                compareByDescending<Pair<SkillIndexEntry, Int>> { it.second }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.first.name },
            )
            .take(20)
            .map { it.first }
    }

    fun token(skillId: String): String = "/skill:$skillId "
}
