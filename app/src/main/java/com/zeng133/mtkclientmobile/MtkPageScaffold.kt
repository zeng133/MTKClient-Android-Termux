package com.zeng133.mtkclientmobile

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.basic.SmallTitle as MiuixSmallTitle
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(bottom = 84.dp)
                .nestedScroll(scrollBehavior.nestedScrollConnection)
        ) {
            content(Modifier.fillMaxSize())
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
    if (backdrop != null) {
        GlassNavigationBar(
            items = items,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            backdrop = backdrop,
            modifier = modifier,
            defaultWindowInsetsPadding = true
        )
    } else {
        TransparentMtkNavigationBar(
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = modifier
        )
    }
}

@Composable
private fun TransparentMtkNavigationBar(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier
) {
    val haptic = LocalHapticFeedback.current
    val items = remember {
        listOf(
            Triple(MiuixIcons.Symbol.Device, "设备", "设备"),
            Triple(MiuixIcons.Symbol.Read, "读取", "读取"),
            Triple(MiuixIcons.Symbol.Edit, "写入", "写入"),
            Triple(MiuixIcons.Symbol.Settings, "设置", "设置")
        )
    }

    // Match Miuix GlassNavigationBar's minimum bottom inset without painting
    // an opaque capsule behind content on devices that cannot run RuntimeShader.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val bottomInset = with(density) {
        maxOf(
            WindowInsets.navigationBars.getBottom(this),
            WindowInsets.displayCutout.getBottom(this),
            WindowInsets.captionBar.getBottom(this),
            24.dp.roundToPx()
        ).toDp()
    }

    Column(modifier = modifier.padding(bottom = bottomInset)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(CircleShape)
                .border(1.dp, MiuixTheme.colorScheme.outline.copy(alpha = 0.55f), CircleShape),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            items.forEachIndexed { index, item ->
                val selected = selectedIndex == index
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(3.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) MiuixTheme.colorScheme.surfaceContainerHigh
                            else Color.Transparent
                        )
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                            onSelect(index)
                        },
                    contentAlignment = androidx.compose.ui.Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(0.dp)
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(item.first),
                            contentDescription = item.third,
                            tint = if (selected) MiuixTheme.colorScheme.onSurface
                            else MiuixTheme.colorScheme.onSurfaceSecondary
                        )
                        Text(
                            text = item.second,
                            fontSize = 11.sp,
                            color = if (selected) MiuixTheme.colorScheme.onSurface
                            else MiuixTheme.colorScheme.onSurfaceSecondary
                        )
                    }
                }
            }
        }
    }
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
