package io.github.mangi.eta.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mangi.eta.data.model.AppearanceUiStyle
import io.github.mangi.eta.ui.app.LocalTintedSurfacePalette
import io.github.mangi.eta.ui.app.LocalUiStyle
import io.github.mangi.eta.ui.app.drawTintedBackdrop
import io.github.mangi.eta.ui.components.coui.CouiLazyScaffoldPage
import io.github.mangi.eta.ui.components.coui.CouiScaffold
import top.yukonga.miuix.kmp.theme.MiuixTheme
import io.github.mangi.eta.ui.layout.WidePageContent
import io.github.mangi.eta.ui.layout.horizontalCutoutPadding
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/**
 * Eta 二级列表页的统一骨架：手机折叠大标题、宽屏固定小标题、顶栏毛玻璃、横屏安全区、
 * 宽屏内容居中、滚动边界触感与越界回弹均由此处统一提供。
 */
@Composable
fun MiuixScaffoldPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    topBarModifier: Modifier = Modifier,
    listModifier: Modifier = Modifier,
    editorScrollIsolation: EditorScrollIsolation? = null,
    content: LazyListScope.() -> Unit,
) {
    // COUI 风格：整页换成 COUI 二级页骨架（灰底 + 大标题弧线折叠顶栏），
    // 页面内的 Card / SmallTitle / 各类 Preference 已按风格自动切换，这里补上页面底色与顶栏。
    // 整页编辑器（editorScrollIsolation）依赖 Miuix 的手势隔离，暂保留原骨架。
    if (LocalUiStyle.current == AppearanceUiStyle.COUI && editorScrollIsolation == null) {
        CouiLazyScaffoldPage(
            title = title,
            onBack = onBack,
            modifier = modifier,
            listState = listState,
            actions = actions,
            content = content,
        )
        return
    }
    val scrollBehavior = MiuixScrollBehavior()
    val pageScrollConnection = remember(scrollBehavior, editorScrollIsolation) {
        editorScrollIsolation?.gate(scrollBehavior.nestedScrollConnection) ?: scrollBehavior.nestedScrollConnection
    }
    val editorOwnsGesture = editorScrollIsolation?.editorOwnsGesture == true
    val pageGestures = editorScrollIsolation?.let { Modifier.editorPageGestures(it) } ?: Modifier
    val pageScrollEffects = if (editorOwnsGesture) Modifier else Modifier.scrollEndHaptic().overScrollVertical()
    val palette = LocalTintedSurfacePalette.current
    val backdrop = rememberTopBarBackdrop(palette?.backdrop?.top ?: MiuixTheme.colorScheme.surface)
    val topBarColor = topBarContainerColor(backdrop)

    WithoutPressRipple {
    Scaffold(
        modifier = modifier.fillMaxSize().then(pageGestures),
        topBar = {
            TopBarBackdrop(backdrop) {
                AdaptiveTopAppBar(
                    title = title,
                    modifier = topBarModifier,
                    color = topBarColor,
                    navigationIcon = { MiuixBackButton(onClick = onBack) },
                    actions = actions,
                    scrollBehavior = scrollBehavior,
                )
            }
        },
    ) { innerPadding ->
        WidePageContent { sidePadding ->
            // 保留 MiuixTheme 注入的默认越界工厂，让短内容页也能回弹到顶栏采样区。
            LazyColumn(
                state = listState,
                modifier = listModifier
                    .fillMaxSize()
                    .horizontalCutoutPadding()
                    .captureForTopBar(backdrop)
                    .drawTintedBackdrop(palette?.backdrop)
                    .then(pageScrollEffects)
                    .nestedScroll(pageScrollConnection),
                contentPadding = PaddingValues(
                    start = sidePadding,
                    top = innerPadding.calculateTopPadding(),
                    end = sidePadding,
                ),
            ) {
                content()
                item(key = "bottom_spacer") {
                    MiuixPageBottomSpacer()
                }
            }
        }
    }
    }
}

/**
 * 自定义内容二级页的低层骨架。调用方负责把顶部 padding、横向安全区与 nested scroll
 * 接入自己的内容；[sidePadding] 用于在宽屏限制实际内容宽度，滚动容器本身仍应保持全宽。
 */
@Composable
fun MiuixScaffold(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (
        paddingValues: PaddingValues,
        scrollBehavior: ScrollBehavior,
        sidePadding: Dp,
    ) -> Unit,
) {
    if (LocalUiStyle.current == AppearanceUiStyle.COUI) {
        // COUI 下顶栏折叠由外层 CouiScaffold 自己的 collapsingState 负责；
        // 这里的占位 ScrollBehavior 未绑定 Miuix TopAppBar，若用默认 -Float.MAX_VALUE 限位与 canScroll={true}，
        // 会在顶栏折叠后通过 nestedScroll.onPreScroll 永久吞掉子 LazyColumn 的全部下滑手势导致页面卡死。
        val dummyScrollBehavior = MiuixScrollBehavior(
            state = rememberTopAppBarState(initialHeightOffsetLimit = 0f),
            canScroll = { false },
        )
        CouiScaffold(
            title = title,
            onBack = onBack,
            modifier = modifier,
            actions = actions,
        ) { contentPadding, _, _, sidePadding ->
            Box(modifier = Modifier.fillMaxSize()) {
                content(contentPadding, dummyScrollBehavior, sidePadding)
            }
        }
        return
    }
    val scrollBehavior = MiuixScrollBehavior()
    val palette = LocalTintedSurfacePalette.current
    val backdrop = rememberTopBarBackdrop(palette?.backdrop?.top ?: MiuixTheme.colorScheme.surface)
    val topBarColor = topBarContainerColor(backdrop)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MiuixTheme.colorScheme.surface,
        topBar = {
            TopBarBackdrop(backdrop) {
                AdaptiveTopAppBar(
                    title = title,
                    color = topBarColor,
                    navigationIcon = { MiuixBackButton(onClick = onBack) },
                    actions = actions,
                    scrollBehavior = scrollBehavior,
                )
            }
        },
    ) { paddingValues ->
        Box(modifier = Modifier.fillMaxSize().captureForTopBar(backdrop).drawTintedBackdrop(palette?.backdrop)) {
            WidePageContent { sidePadding ->
                content(paddingValues, scrollBehavior, sidePadding)
            }
        }
    }
}

@Composable
fun MiuixPageBottomSpacer(modifier: Modifier = Modifier) {
    Spacer(
        modifier = modifier
            .height(24.dp)
            .navigationBarsPadding(),
    )
}
