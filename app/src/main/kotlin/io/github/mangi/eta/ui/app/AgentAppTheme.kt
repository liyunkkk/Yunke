package io.github.mangi.eta.ui.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme as materialDarkColorScheme
import androidx.compose.material3.lightColorScheme as materialLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import io.github.mangi.eta.ui.haptics.ApplyTouchHapticFeedbackEnabled
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.menu.ProvideCouiMenuBackdrop
import com.itos.coui.theme.CouiPresets
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiDarkTheme
import io.github.mangi.eta.data.model.AppearanceAccentColor
import io.github.mangi.eta.data.model.AppearancePaletteStyle
import io.github.mangi.eta.data.model.AppearanceSettings
import io.github.mangi.eta.data.model.AppearanceThemeMode
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.components.DemandSceneBackdrop
import io.github.mangi.eta.ui.components.LocalSteppedAnimationClock
import io.github.mangi.eta.ui.components.EtaTopLayerHost
import io.github.mangi.eta.ui.components.EtaTopLayerState
import io.github.mangi.eta.ui.components.captureGlassBackdrop
import io.github.mangi.eta.ui.components.rememberGlassBackdrop
import io.github.mangi.eta.ui.components.rememberSteppedAnimationClock
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.theme.platformDynamicColors
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils.Companion.MiuixPopupHost

@Composable
fun AgentAppTheme(
    appearance: AppearanceSettings,
    applyInterfaceScale: Boolean = false,
    provideGlassHost: Boolean = false,
    onResolvedDarkModeChange: (Boolean) -> Unit = {},
    systemOverlay: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val isDark = when (appearance.themeMode) {
        AppearanceThemeMode.SYSTEM -> systemDark
        AppearanceThemeMode.LIGHT -> false
        AppearanceThemeMode.DARK -> true
    }
    val colorSchemeMode = when {
        !appearance.monetEnabled && appearance.themeMode == AppearanceThemeMode.LIGHT -> ColorSchemeMode.Light
        !appearance.monetEnabled && appearance.themeMode == AppearanceThemeMode.DARK -> ColorSchemeMode.Dark
        !appearance.monetEnabled -> ColorSchemeMode.System
        appearance.themeMode == AppearanceThemeMode.LIGHT -> ColorSchemeMode.MonetLight
        appearance.themeMode == AppearanceThemeMode.DARK -> ColorSchemeMode.MonetDark
        else -> ColorSchemeMode.MonetSystem
    }
    val systemDynamicPrimary = if (
        appearance.accentColor == AppearanceAccentColor.SYSTEM &&
        (
            (appearance.monetEnabled && appearance.paletteStyle != AppearancePaletteStyle.TONAL_SPOT) ||
                appearance.tintedBackgroundEnabled
        )
    ) {
        platformDynamicColors(isDark).primary
    } else {
        null
    }
    val selectedManualSeed = when (appearance.accentColor) {
        AppearanceAccentColor.SYSTEM -> null
        AppearanceAccentColor.CUSTOM -> customHueToSeedColor(appearance.customAccentHue)
        else -> appearance.accentColor.seedColor()
    }
    val keyColor = when {
        !appearance.monetEnabled -> null
        appearance.accentColor == AppearanceAccentColor.SYSTEM -> systemDynamicPrimary
        else -> selectedManualSeed
    }
    val controller = remember(appearance, colorSchemeMode, keyColor, isDark) {
        ThemeController(
            colorSchemeMode = colorSchemeMode,
            keyColor = keyColor,
            colorSpec = ThemeColorSpec.Spec2025,
            paletteStyle = appearance.paletteStyle.toMiuixPaletteStyle(),
            isDark = isDark,
        )
    }

    LaunchedEffect(isDark) { onResolvedDarkModeChange(isDark) }

    val currentContent by rememberUpdatedState(content)
    // 切换 UI 样式时移动同一内容树，保留导航栈、页面草稿与正在运行的任务状态。
    val currentIsDark by rememberUpdatedState(isDark)
    val scopedContent = remember {
        movableContentOf {
            // MaterialTheme 仅向 markdown-renderer-m3 等 Material 组件提供与当前样式一致的颜色上下文。
            MaterialTheme(colorScheme = miuixBackedMaterialColors(currentIsDark)) {
                ApplyTouchHapticFeedbackEnabled()
                currentContent()
            }
        }
    }

    MiuixTheme(controller = controller) {
        val baseMiuixColors = MiuixTheme.colorScheme
        val pureBlack = (appearance.monetEnabled || appearance.tintedBackgroundEnabled) &&
            appearance.pureBlackEnabled && isDark
        // 仅当用户主动开启「全局背景跟随主题色」时派生微染全局色板；默认关闭时为 null，严格保持当前纯白/中性深灰底色。
        val tintedPalette: TintedSurfacePalette? = remember(
            appearance.tintedBackgroundEnabled,
            appearance.accentColor,
            appearance.customAccentHue,
            appearance.pureBlackEnabled,
            isDark,
            systemDynamicPrimary,
        ) {
            if (!appearance.tintedBackgroundEnabled) {
                null
            } else {
                val effectiveSeed = resolveEffectiveAccentSeed(
                    appearance = appearance,
                    systemPrimary = systemDynamicPrimary,
                )
                deriveTintedSurfacePalette(
                    seed = effectiveSeed,
                    isDark = isDark,
                    pureBlack = appearance.pureBlackEnabled,
                    choice = if (appearance.accentColor == AppearanceAccentColor.SYSTEM && systemDynamicPrimary == null) {
                        AppearanceAccentColor.MIST
                    } else {
                        appearance.accentColor
                    },
                )
            }
        }
        // COUI 下无莫奈开关，手动选择的主题色始终生效；Miuix 下在莫奈关闭时生效。
        // 选“默认/系统取色”且未开全局微染背景时保持各自默认蓝与中性底色。
        val applyManualAccent = (appearance.uiStyle == AppearanceUiStyle.COUI || !appearance.monetEnabled) &&
            selectedManualSeed != null
        val customAccent: Color? = when {
            tintedPalette != null -> tintedPalette.accent
            applyManualAccent && selectedManualSeed != null -> {
                if (isDark) lerp(selectedManualSeed, Color.White, 0.28f) else selectedManualSeed
            }
            else -> null
        }
        val customOnAccent: Color? = when {
            tintedPalette != null -> tintedPalette.onAccent
            customAccent != null -> if (customAccent.luminance() > 0.5f) Color(0xE6000000) else Color.White
            else -> null
        }
        val couiPreset = if (isDark) CouiPresets.Dark else CouiPresets.Light
        val couiNative = when {
            tintedPalette != null -> couiPreset.copy(
                background = tintedPalette.pageBg,
                surface = tintedPalette.pageBg,
                menuSurface = tintedPalette.sheetBg,
                onSurface = tintedPalette.ink,
                onSurfaceVariant = tintedPalette.mutedInk,
                outlineVariant = tintedPalette.outline,
                accent = tintedPalette.accent,
                onAccent = tintedPalette.onAccent,
                accentOnSurface = tintedPalette.accent,
                checkboxAccent = tintedPalette.accent,
                menuCheckboxAccent = tintedPalette.accent,
            )
            customAccent != null && customOnAccent != null -> couiPreset.copy(
                accent = customAccent,
                onAccent = customOnAccent,
                accentOnSurface = customAccent,
                checkboxAccent = customAccent,
                menuCheckboxAccent = customAccent,
            )
            else -> couiPreset
        }
        val themedMiuixColors = remember(
            baseMiuixColors,
            appearance.uiStyle,
            pureBlack,
            isDark,
            customAccent,
            tintedPalette,
        ) {
            when {
                tintedPalette != null -> baseMiuixColors.copy(
                    primary = tintedPalette.accent,
                    onPrimary = tintedPalette.onAccent,
                    primaryContainer = tintedPalette.accentContainer,
                    onPrimaryContainer = tintedPalette.onAccentContainer,
                    secondary = tintedPalette.secondary,
                    secondaryContainer = tintedPalette.secondaryContainer,
                    onSecondaryContainer = tintedPalette.ink,
                    background = tintedPalette.pageBg,
                    surface = tintedPalette.pageBg,
                    surfaceVariant = tintedPalette.subtleBg,
                    surfaceContainer = tintedPalette.cardBg,
                    surfaceContainerHigh = tintedPalette.subtleBg,
                    surfaceContainerHighest = tintedPalette.strongestBg,
                    onBackground = tintedPalette.ink,
                    onSurface = tintedPalette.ink,
                    onSurfaceContainer = tintedPalette.ink,
                    onSurfaceSecondary = tintedPalette.mutedInk,
                    onSurfaceVariantSummary = tintedPalette.faintInk,
                    onSurfaceVariantActions = tintedPalette.mutedInk,
                    outline = tintedPalette.outline,
                    dividerLine = tintedPalette.outline,
                )
                appearance.uiStyle == AppearanceUiStyle.COUI -> {
                    val accentContainer = couiNative.accent.copy(alpha = if (isDark) 0.22f else 0.12f)
                    baseMiuixColors.copy(
                        primary = couiNative.accent,
                        onPrimary = couiNative.onAccent,
                        primaryContainer = accentContainer,
                        onPrimaryContainer = couiNative.accent,
                        secondaryContainer = if (isDark) Color(0xFF282A2E) else Color(0xFFECEEF1),
                        onSecondaryContainer = couiNative.onSurface,
                        tertiaryContainer = accentContainer,
                        onTertiaryContainer = couiNative.accent,
                        background = couiNative.background,
                        surface = if (isDark) Color(0xFF121214) else Color.White,
                        surfaceContainer = if (isDark) Color(0xFF1E2024) else Color(0xFFF4F5F7),
                        surfaceContainerHigh = if (isDark) Color(0xFF282A2E) else Color(0xFFEBECEE),
                        surfaceContainerHighest = if (isDark) Color(0xFF32353A) else Color(0xFFE2E4E8),
                        onBackground = couiNative.onSurface,
                        onSurface = couiNative.onSurface,
                        onSurfaceContainer = couiNative.onSurface,
                        onSurfaceVariantSummary = couiNative.onSurfaceVariant,
                        onSurfaceVariantActions = couiNative.onSurfaceVariant,
                        outline = if (isDark) Color(0xFF3A3C42) else Color(0xFFDCDFE4),
                        dividerLine = couiNative.outlineVariant,
                    )
                }
                pureBlack -> baseMiuixColors.copy(
                    background = Color.Black,
                    surface = Color.Black,
                )
                else -> baseMiuixColors
            }.let { colors ->
                // Miuix 风格下同样套用所选主题色（COUI 与微染分支已处理）。
                if (tintedPalette == null && customAccent != null && customOnAccent != null && appearance.uiStyle != AppearanceUiStyle.COUI) {
                    val container = customAccent.copy(alpha = if (isDark) 0.22f else 0.12f)
                    colors.copy(
                        primary = customAccent,
                        onPrimary = customOnAccent,
                        primaryContainer = container,
                        onPrimaryContainer = customAccent,
                        tertiaryContainer = container,
                        onTertiaryContainer = customAccent,
                    )
                } else {
                    colors
                }
            }
        }

        val blurSupported = isRuntimeShaderSupported()

        val platformDensity = LocalDensity.current
        val appDensity = remember(platformDensity, appearance.interfaceScale, applyInterfaceScale) {
            if (applyInterfaceScale) {
                Density(
                    density = platformDensity.density * appearance.interfaceScale,
                    fontScale = platformDensity.fontScale,
                )
            } else {
                platformDensity
            }
        }

        // COUI 风格下保持系统默认字体族（完整继承系统自定义字体与字重补偿），并以 sp 统一定义字号阶梯；
        // 避免使用 CouiTextKind.ItemValue 的固定 dp 字号与硬编码无衬线细体导致正文与步骤/推理字体割裂或大小倒挂。
        val baseTextStyles = MiuixTheme.textStyles
        val themedTextStyles = if (appearance.uiStyle == AppearanceUiStyle.COUI) {
            remember(baseTextStyles) {
                baseTextStyles.copy(
                    main = baseTextStyles.main.copy(fontSize = 15.sp, fontWeight = FontWeight.Normal),
                    body1 = baseTextStyles.body1.copy(fontSize = 15.sp, fontWeight = FontWeight.Normal),
                    body2 = baseTextStyles.body2.copy(fontSize = 13.5.sp, fontWeight = FontWeight.Normal),
                    headline1 = baseTextStyles.headline1.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium),
                    headline2 = baseTextStyles.headline2.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                    subtitle = baseTextStyles.subtitle.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                    footnote1 = baseTextStyles.footnote1.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Normal),
                    footnote2 = baseTextStyles.footnote2.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Normal),
                    title4 = baseTextStyles.title4.copy(fontSize = 18.sp, fontWeight = FontWeight.Medium),
                )
            }
        } else {
            baseTextStyles
        }
        MiuixTheme(colors = themedMiuixColors, textStyles = themedTextStyles) {
            CompositionLocalProvider(
                LocalBlurEnabled provides appearance.blurEnabled,
                LocalTopBarBlurStyle provides appearance.topBarBlurStyle,
                LocalPlatformDensity provides platformDensity,
                LocalDensity provides appDensity,
                LocalContentColor provides themedMiuixColors.onBackground,
                LocalAppearanceSettings provides appearance,
                LocalSteppedAnimationClock provides rememberSteppedAnimationClock(),
                LocalUiStyle provides appearance.uiStyle,
                LocalTintedSurfacePalette provides tintedPalette,
                LocalCouiDarkTheme provides isDark,
                // 关闭常驻 AGSL 轮廓光着色器，避免滚动与页面切换时在按钮层频繁提交 RuntimeShader。
                LocalCouiContourGlowEnabled provides false,
            ) {
                if (appearance.uiStyle == AppearanceUiStyle.COUI) {
                    // 不在根窗口常驻 ProvideCouiMenuBackdrop（会挂全窗 ViewTreeObserver.OnPreDrawListener
                    // 并在每帧重录整窗 GraphicsLayer）；弹窗与菜单在 backdrop == null 时自动走 COUI 原生纯色层。
                    CouiTheme(darkTheme = isDark, colorScheme = couiNative) {
                        scopedContent()
                    }
                } else if (provideGlassHost) {
                    val surfaceColor = themedMiuixColors.surface
                    val delegateBackdrop = rememberGlassBackdrop(surfaceColor)
                    val sceneBackdrop = remember(delegateBackdrop, surfaceColor) {
                        delegateBackdrop?.let { DemandSceneBackdrop(it, fallbackColor = surfaceColor) }
                    }
                    val topLayer = remember { EtaTopLayerState() }
                    var hasActiveMiuixPopup by remember { mutableStateOf(false) }
                    var hasActiveTopLayerOverlay by remember { mutableStateOf(false) }
                    val hasActiveOverlay = hasActiveMiuixPopup || hasActiveTopLayerOverlay
                    val captureActive = hasActiveOverlay || sceneBackdrop?.isActive == true
                    if (sceneBackdrop != null) {
                        SideEffect {
                            sceneBackdrop.setDelegateAttached(captureActive)
                        }
                        LaunchedEffect(sceneBackdrop.isActive, hasActiveOverlay) {
                            if (!sceneBackdrop.isActive || hasActiveOverlay) return@LaunchedEffect
                            while (sceneBackdrop.isActive && !hasActiveOverlay) {
                                delay(250L)
                                sceneBackdrop.refreshIdleState()
                            }
                        }
                    }
                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        containerColor = Color.Transparent,
                        contentWindowInsets = WindowInsets(0),
                        popupHost = {
                            Box(
                                modifier = Modifier.onSizeChanged { size ->
                                    hasActiveMiuixPopup = size.width > 0 && size.height > 0
                                },
                            ) {
                                MiuixPopupHost()
                            }
                        },
                    ) {
                        CompositionLocalProvider(
                            LocalGlassSceneBackdrop provides sceneBackdrop,
                            LocalEtaTopLayer provides topLayer,
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .captureGlassBackdrop(
                                            if (captureActive) delegateBackdrop else null,
                                        ),
                                ) {
                                    scopedContent()
                                }
                                EtaTopLayerHost(
                                    state = topLayer,
                                    onActiveOverlayChanged = { hasActiveTopLayerOverlay = it },
                                )
                            }
                        }
                    }
                } else {
                    scopedContent()
                }
            }
        }
    }
}

private fun AppearancePaletteStyle.toMiuixPaletteStyle(): ThemePaletteStyle = when (this) {
    AppearancePaletteStyle.TONAL_SPOT -> ThemePaletteStyle.TonalSpot
    AppearancePaletteStyle.NEUTRAL -> ThemePaletteStyle.Neutral
    AppearancePaletteStyle.VIBRANT -> ThemePaletteStyle.Vibrant
    AppearancePaletteStyle.EXPRESSIVE -> ThemePaletteStyle.Expressive
    AppearancePaletteStyle.RAINBOW -> ThemePaletteStyle.Rainbow
    AppearancePaletteStyle.FRUIT_SALAD -> ThemePaletteStyle.FruitSalad
    AppearancePaletteStyle.MONOCHROME -> ThemePaletteStyle.Monochrome
    AppearancePaletteStyle.FIDELITY -> ThemePaletteStyle.Fidelity
    AppearancePaletteStyle.CONTENT -> ThemePaletteStyle.Content
    AppearancePaletteStyle.CMF -> ThemePaletteStyle.Cmf
}

internal fun AppearanceAccentColor.seedColor(): Color = when (this) {
    AppearanceAccentColor.SYSTEM, AppearanceAccentColor.BLUE -> Color(0xFF3482FF)
    AppearanceAccentColor.PURPLE -> Color(0xFF6750A4)
    AppearanceAccentColor.PINK -> Color(0xFFD81B60)
    AppearanceAccentColor.RED -> Color(0xFFD32F2F)
    AppearanceAccentColor.ORANGE -> Color(0xFFE66A00)
    AppearanceAccentColor.YELLOW -> Color(0xFFC78A00)
    AppearanceAccentColor.GREEN -> Color(0xFF1B8A4E)
    AppearanceAccentColor.TEAL -> Color(0xFF00838F)
    AppearanceAccentColor.MIST -> Color(0xFF3B76CC)
    AppearanceAccentColor.DAIQING -> Color(0xFF327A73)
    AppearanceAccentColor.DUSK -> Color(0xFF6C54A8)
    AppearanceAccentColor.TURQUOISE -> Color(0xFF21858C)
    AppearanceAccentColor.AMBER -> Color(0xFFB67422)
    AppearanceAccentColor.GRAPHITE -> Color(0xFF5A6370)
    AppearanceAccentColor.CUSTOM -> customHueToSeedColor(io.github.mangi.eta.data.model.DEFAULT_CUSTOM_ACCENT_HUE)
}

@Composable
private fun miuixBackedMaterialColors(isDark: Boolean): androidx.compose.material3.ColorScheme {
    val c = MiuixTheme.colorScheme
    val tinted = LocalTintedSurfacePalette.current
    return remember(c, isDark, tinted) {
        if (isDark) {
            materialDarkColorScheme(
                primary = c.primary, onPrimary = c.onPrimary,
                primaryContainer = c.primaryContainer, onPrimaryContainer = c.onPrimaryContainer,
                secondary = c.secondary, onSecondary = c.onSecondary,
                secondaryContainer = c.secondaryContainer, onSecondaryContainer = c.onSecondaryContainer,
                background = c.background, onBackground = c.onBackground,
                surface = c.surface, onSurface = c.onSurface,
                surfaceVariant = c.surfaceVariant, onSurfaceVariant = c.onSurfaceSecondary,
                error = c.error, onError = c.onError,
                errorContainer = c.errorContainer, onErrorContainer = c.onErrorContainer,
                outline = tinted?.fieldOutline ?: c.outline, outlineVariant = c.outline,
                surfaceTint = if (tinted != null) Color.Transparent else c.primary,
                surfaceContainer = c.surfaceContainer, surfaceContainerHigh = c.surfaceContainerHigh,
                surfaceContainerHighest = c.surfaceContainerHigh,
                surfaceContainerLow = c.surface, surfaceContainerLowest = c.surface,
            )
        } else {
            materialLightColorScheme(
                primary = c.primary, onPrimary = c.onPrimary,
                primaryContainer = c.primaryContainer, onPrimaryContainer = c.onPrimaryContainer,
                secondary = c.secondary, onSecondary = c.onSecondary,
                secondaryContainer = c.secondaryContainer, onSecondaryContainer = c.onSecondaryContainer,
                background = c.background, onBackground = c.onBackground,
                surface = c.surface, onSurface = c.onSurface,
                surfaceVariant = c.surfaceVariant, onSurfaceVariant = c.onSurfaceSecondary,
                error = c.error, onError = c.onError,
                errorContainer = c.errorContainer, onErrorContainer = c.onErrorContainer,
                outline = tinted?.fieldOutline ?: c.outline, outlineVariant = c.outline,
                surfaceTint = if (tinted != null) Color.Transparent else c.primary,
                surfaceContainer = c.surfaceContainer, surfaceContainerHigh = c.surfaceContainerHigh,
                surfaceContainerHighest = c.surfaceContainerHigh,
                surfaceContainerLow = c.surface, surfaceContainerLowest = c.surface,
            )
        }
    }
}
