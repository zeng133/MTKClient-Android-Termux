package com.zeng133.mtkclientmobile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.basic.SmallTitle as MiuixSmallTitle
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Device
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Read
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val LocalMtkOverscrollOffset = compositionLocalOf<((Float) -> Unit)?> { null }

/**
 * Each destination owns its Miuix Scaffold and collapsing large-title app bar.
 * The root navigation shell remains separate, so every destination gets its own scroll state.
 */
@Composable
internal fun MtkPageScaffold(
    title: String,
    scrollBehavior: top.yukonga.miuix.kmp.basic.ScrollBehavior,
    onBack: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null,
    content: @Composable (Modifier) -> Unit
) {
    MiuixScaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MiuixTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            GlassTopAppBar(
                title = title,
                largeTitle = title,
                expandable = true,
                scrollBehavior = scrollBehavior,
                backdrop = null,
                progressiveBlur = false,
                navigationIcon = {
                    if (onBack != null) {
                        GlassIconButton(onClick = onBack) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                contentDescription = "返回"
                            )
                        }
                    }
                },
                actions = {
                    if (onMore != null) {
                        GlassIconButton(onClick = onMore) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                                contentDescription = "设置"
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        val onOverscrollChanged = remember(scrollBehavior.state) {
            { offset: Float -> scrollBehavior.state.overscrollOffset = offset }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .nestedScroll(scrollBehavior.nestedScrollConnection)
        ) {
            CompositionLocalProvider(
                LocalMtkOverscrollOffset provides onOverscrollChanged
            ) {
                content(Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
internal fun MtkBottomNavigationBar(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    backdrop: LayerBackdrop?,
    modifier: Modifier = Modifier
) {
    val items = remember {
        listOf(
            GlassNavigationItem(MiuixIcons.Symbol.Device.toImageVector(), "设备"),
            GlassNavigationItem(MiuixIcons.Symbol.Read.toImageVector(), "读取"),
            GlassNavigationItem(MiuixIcons.Symbol.Edit.toImageVector(), "写入"),
            GlassNavigationItem(MiuixIcons.Symbol.Settings.toImageVector(), "设置")
        )
    }
    GlassNavigationBar(
        items = items,
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        backdrop = backdrop,
        modifier = modifier,
        defaultWindowInsetsPadding = true
    )
}

/** Miuix-native section label used by grouped cards. */
@Composable
internal fun MtkSectionTitle(
    text: String,
    modifier: Modifier = Modifier
) {
    MiuixSmallTitle(
        text = text,
        modifier = modifier,
        insideMargin = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
    )
}
