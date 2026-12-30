package io.github.mangi.eta.data.model

import kotlinx.serialization.Serializable

const val MIN_INTERFACE_SCALE = 0.7f
const val MAX_INTERFACE_SCALE = 1.3f
const val DEFAULT_INTERFACE_SCALE = 1f
const val DEFAULT_CUSTOM_ACCENT_HUE = 215f

@Serializable
data class AppearanceSettings(
    val uiStyle: AppearanceUiStyle = AppearanceUiStyle.Default,
    val themeMode: AppearanceThemeMode = AppearanceThemeMode.LIGHT,
    val monetEnabled: Boolean = false,
    val paletteStyle: AppearancePaletteStyle = AppearancePaletteStyle.NEUTRAL,
    val accentColor: AppearanceAccentColor = AppearanceAccentColor.SYSTEM,
    /** 全局背景跟随主题色：默认关闭，保持当前纯白/中性深灰默认底色；开启后按所选主题色派生协调微染底色。 */
    val tintedBackgroundEnabled: Boolean = false,
    /** 自定义主题色相（0f..360f），在 [AppearanceAccentColor.CUSTOM] 时生效。 */
    val customAccentHue: Float = DEFAULT_CUSTOM_ACCENT_HUE,
    val pureBlackEnabled: Boolean = false,
    val blurEnabled: Boolean = true,
    val progressiveBlurEnabled: Boolean = true,
    val topBarBlurStyle: AppearanceTopBarBlurStyle = AppearanceTopBarBlurStyle.GAUSSIAN,
    val swipeDismissEnabled: Boolean = true,
    val predictiveBackEnabled: Boolean = false,
    val interfaceScale: Float = DEFAULT_INTERFACE_SCALE,
    val morphLoadingIndicator: Boolean = true,
    val morphLoadingBeforeResponseOnly: Boolean = false,
    val messageTimestampsEnabled: Boolean = false,
    /**
     * 本轮已给出正文回答、且生成停下之后，回答之前的内容怎么收（档位见 [AnswerFoldLevel]）。
     *
     * 用户手动点开/收起过的分组始终优先于本策略；[AnswerFoldLevel.NONE] 则完全不自动收起。
     */
    val answerFoldLevel: AnswerFoldLevel = AnswerFoldLevel.AGGRESSIVE,
    val appIcon: AppearanceAppIcon = AppearanceAppIcon.PEARL,
) {
    fun normalized(): AppearanceSettings = copy(
        interfaceScale = normalizeInterfaceScale(interfaceScale),
        customAccentHue = normalizeCustomAccentHue(customAccentHue),
    )
}

@Serializable
enum class AppearanceUiStyle(val persistedValue: String) {
    COUI("coui"),
    MIUIX("miuix");

    val isCoui: Boolean
        get() = this == COUI

    companion object {
        val Default = MIUIX
        // 仅在需要让已有用户重新采用默认样式时递增。
        internal const val DEFAULT_REVISION = 1

        fun fromPersistedValue(value: String?): AppearanceUiStyle =
            entries.firstOrNull { it.persistedValue == value } ?: Default
    }
}

@Serializable
enum class AppearanceThemeMode(val persistedValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromPersistedValue(value: String?): AppearanceThemeMode =
            entries.firstOrNull { it.persistedValue == value } ?: LIGHT
    }
}

@Serializable
enum class AppearancePaletteStyle(val persistedValue: String) {
    TONAL_SPOT("tonal_spot"),
    NEUTRAL("neutral"),
    VIBRANT("vibrant"),
    EXPRESSIVE("expressive"),
    RAINBOW("rainbow"),
    FRUIT_SALAD("fruit_salad"),
    MONOCHROME("monochrome"),
    FIDELITY("fidelity"),
    CONTENT("content"),
    CMF("cmf");

    companion object {
        fun fromPersistedValue(value: String?): AppearancePaletteStyle =
            entries.firstOrNull { it.persistedValue == value } ?: NEUTRAL
    }
}

@Serializable
enum class AppearanceAccentColor(val persistedValue: String) {
    SYSTEM("system"),
    BLUE("blue"),
    PURPLE("purple"),
    PINK("pink"),
    RED("red"),
    ORANGE("orange"),
    YELLOW("yellow"),
    GREEN("green"),
    TEAL("teal"),
    MIST("mist"),
    DAIQING("daiqing"),
    DUSK("dusk"),
    TURQUOISE("turquoise"),
    AMBER("amber"),
    GRAPHITE("graphite"),
    CUSTOM("custom");

    companion object {
        fun fromPersistedValue(value: String?): AppearanceAccentColor =
            entries.firstOrNull { it.persistedValue == value } ?: SYSTEM
    }
}

@Serializable
enum class AppearanceTopBarBlurStyle(val persistedValue: String) {
    GAUSSIAN("gaussian"),
    PROGRESSIVE("progressive");

    companion object {
        fun fromPersistedValue(value: String?): AppearanceTopBarBlurStyle =
            entries.firstOrNull { it.persistedValue == value } ?: GAUSSIAN
    }
}

/**
 * 「回答出现后收起本轮内容」的分级。枚举顺序即设置页选项顺序。
 *
 * 三档共用同一套收起时机：只在整轮停下（非生成、非暂停、非压缩中）后生效，
 * 且手动点过的分组永远优先。差别只在收起的范围：
 */
@Serializable
enum class AnswerFoldLevel(val persistedValue: String) {
    /**
     * 激进：只保留用户消息与本轮最后一条正文回复；中间的文字回复、提示、重连等
     * 与思考/工具步骤并成同一条工作过程卡片，点开可读全部内容。
     */
    AGGRESSIVE("aggressive"),

    /** 普通：只把思考与工具步骤收进「已完成 N 个步骤」卡片，中间文字回复照常显示。 */
    NORMAL("normal"),

    /** 不折叠：始终摊开，只有运行中/尾部跟随等旧有默认展开规则。 */
    NONE("none");

    companion object {
        fun fromPersistedValue(value: String?): AnswerFoldLevel =
            entries.firstOrNull { it.persistedValue == value } ?: AGGRESSIVE
    }
}

@Serializable
enum class AppearanceAppIcon(val persistedValue: String) {
    OBSIDIAN("obsidian"),
    PEARL("pearl"),
    INDIGO("indigo");

    companion object {
        fun fromPersistedValue(value: String?): AppearanceAppIcon =
            entries.firstOrNull { it.persistedValue == value } ?: PEARL
    }
}

fun normalizeInterfaceScale(value: Float): Float =
    if (value.isFinite()) {
        value.coerceIn(MIN_INTERFACE_SCALE, MAX_INTERFACE_SCALE)
    } else {
        DEFAULT_INTERFACE_SCALE
    }

fun normalizeCustomAccentHue(value: Float): Float =
    if (value.isFinite()) {
        val mod = value % 360f
        if (mod < 0f) mod + 360f else mod
    } else {
        DEFAULT_CUSTOM_ACCENT_HUE
    }
