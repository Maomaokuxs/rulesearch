package com.rulesearch.app.ui

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rulesearch.app.UiStyle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 搜索输入框（独立搜索页专用，48dp）。
 * 下拉已删（2026-11-10）：历史/建议改走独立搜索页，本文件只剩纯输入框，
 * 不再有 Popup/自定义 layout/高度随键盘调整/zIndex 等悬浮逻辑。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun SearchInput(
    text: String,
    onTextChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    modifier: Modifier = Modifier,
    autoFocus: Boolean = false,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedContentScope,
) {
    val hyper = LocalUiStyle.current == UiStyle.HYPER
    // 液态时搜索框用底栏同款玻璃（通透+边缘折射高光），取消周围描边
    val liquid = LocalGlass.current.liquid
    val placeholderAlpha = if (liquid) 0.80f else 0.62f
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(autoFocus) {
        if (autoFocus) focusRequester.requestFocus()
    }
    val boxH = 48.dp
    val btnSize = 38.dp
    val iconSize = 20.dp
    val searchBoxState = with(sharedTransitionScope) {
        rememberSharedContentState(key = "searchBox")
    }
    // 只对装 TextField 的这个 Box 做共享过渡（搜索页 ↔ 结果页同 key、同 48dp）。
    // sharedBounds + RemeasureToBounds：按动画尺寸逐帧重测量，文字全程不缩放。
    // 门控已删（2026-11-10）：sharedBounds 必须无条件挂上——退出侧内容按上一帧布局
    // 参与过渡，门控 false 时退出侧布局里根本没有该元素，第一次过渡只剩淡入淡出、
    // 看起来"过快"，且 search() 里按新旧关键词重算门控会把搜索页→结果页的过渡也掐掉。
    Box(
        modifier = modifier.fillMaxWidth().height(boxH).then(
            with(sharedTransitionScope) {
                Modifier.sharedBounds(
                    sharedContentState = searchBoxState,
                    animatedVisibilityScope = animatedVisibilityScope,
                    enter = fadeIn(tween(durationMillis = 300)),
                    exit = fadeOut(tween(durationMillis = 300)),
                    boundsTransform = { _, _ -> tween(durationMillis = 300) },
                    resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                )
            }
        )
    ) {
        if (hyper) {
            // Miuix：与首页/结果页静态框同规格——体育场椭圆、2dp 文字色描边（深色反白）、
            // 左侧放大镜、右侧黑胶囊「搜索」按钮（上下各留 6dp、左右内边距 28dp）。
            // Miuix TextField 形状固定改不了，输入区用 BasicTextField 自绘。
            val boxShape = RoundedCornerShape(percent = 50)
            Row(
                modifier = Modifier.fillMaxWidth().height(boxH)
                    // 全局玻璃适配：真采样毛玻璃/液态，压层保文字清晰；关时原实心
                    .glassSurface(boxShape, MiuixTheme.colorScheme.secondaryContainer, emphasis = true)
                    .then(
                        if (liquid) Modifier else Modifier.border(
                            width = 2.dp,
                            color = MiuixTheme.colorScheme.onSurface,
                            shape = boxShape,
                        )
                    )
                    // 点框内空白（图标/留白）也聚焦输入
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { focusRequester.requestFocus() }
                    .padding(start = 20.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = if (text.isBlank()) MiuixTheme.colorScheme.onSurface.copy(alpha = placeholderAlpha)
                    else MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.size(8.dp))
                BasicTextField(
                    value = text,
                    onValueChange = onTextChange,
                    modifier = Modifier.weight(1f)
                        .focusRequester(focusRequester),
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch(text) }),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (text.isEmpty()) {
                                Text(
                                    text = "搜网盘 / 磁力",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = placeholderAlpha),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            innerTextField()
                        }
                    },
                )
                Spacer(Modifier.size(8.dp))
                // 黑胶囊搜索按钮：与静态框同规格，深色反白走 primary/onPrimary
                Box(
                    modifier = Modifier.height(boxH - 12.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(MiuixTheme.colorScheme.primary)
                        .clickable { onSearch(text) }
                        .padding(horizontal = 28.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "搜索",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onPrimary,
                    )
                }
            }
        } else {
            TextField(
                value = text,
                onValueChange = onTextChange,
                label = "搜索资源",
                useLabelAsPlaceholder = true,
                modifier = Modifier.fillMaxWidth().height(boxH)
                    .focusRequester(focusRequester),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch(text) }),
                textStyle = MiuixTheme.textStyles.main.copy(fontSize = 14.sp),
                insideMargin = DpSize(16.dp, 8.dp),
                trailingIcon = { Spacer(Modifier.size(btnSize)) },
            )
            // 蓝色圆形搜索按钮：手动 overlay 在右侧
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 5.dp)
                    .size(btnSize)
                    .clip(CircleShape)
                    .background(MiuixTheme.colorScheme.primary)
                    .clickable { onSearch(text) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = "搜索",
                    tint = MiuixTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(iconSize),
                )
            }
        }
    }
}

/**
 * 静态搜索框（首页 56dp / 结果页 48dp）：只做展示，点开独立搜索页。
 * 外观与 Miuix TextField 一致（16dp 圆角、secondaryContainer 底），
 * 但不是输入框——不聚焦、不弹键盘，从根上没有下拉可盖的东西。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun SearchBoxStatic(
    displayText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    boxH: Dp = 56.dp,
    showSearchButton: Boolean = false,
    showFunnel: Boolean = false,
    funnelActive: Boolean = false,
    onFunnelClick: () -> Unit = {},
    shadow: Boolean = false,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedContentScope,
) {
    val hyper = LocalUiStyle.current == UiStyle.HYPER
    val liquid = LocalGlass.current.liquid
    val placeholderAlpha = if (liquid) 0.80f else 0.62f
    val btnSize = when {
        boxH >= 56.dp -> if (hyper) 48.dp else 46.dp
        else -> if (hyper) 40.dp else 38.dp
    }
    val iconSize = when {
        boxH >= 56.dp -> if (hyper) 26.dp else 24.dp
        else -> if (hyper) 22.dp else 20.dp
    }
    val fontSize = if (boxH >= 56.dp) 15.sp else 14.sp
    // Miuix：体育场圆角（半径为高度一半）；经典 16dp 圆角
    val boxShape = if (hyper) RoundedCornerShape(percent = 50) else RoundedCornerShape(16.dp)
    val searchBoxState = with(sharedTransitionScope) {
        rememberSharedContentState(key = "searchBox")
    }
    // 共享过渡无条件挂上（同 SearchInput 的门控说明）；1dp 描边让首页框边缘一眼可见：
    // onSurface 25% alpha，浅色下是深灰、深色下是浅灰，两边都看得清。
    Box(
        modifier = modifier.fillMaxWidth().height(boxH).then(
            with(sharedTransitionScope) {
                Modifier.sharedBounds(
                    sharedContentState = searchBoxState,
                    animatedVisibilityScope = animatedVisibilityScope,
                    enter = fadeIn(tween(durationMillis = 300)),
                    exit = fadeOut(tween(durationMillis = 300)),
                    boundsTransform = { _, _ -> tween(durationMillis = 300) },
                    resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                )
            }
        )
            // 首页沉底时带阴影，与背景分开轮廓（结果页顶部框不带）。
            // 玻璃生效时去掉投影：阴影画在半透明玻璃层后会从框内透出，很难看，
            // 轮廓靠玻璃高光描边 + 外层 2dp 描边区分。
            .then(
                if (shadow && !LocalGlass.current.active) {
                    Modifier.shadow(elevation = 10.dp, shape = boxShape)
                } else Modifier
            )
            // 全局玻璃适配（仅 Miuix 生效，经典 LocalGlass 不激活回原实心）
            .glassSurface(boxShape, MiuixTheme.colorScheme.secondaryContainer, emphasis = true)
            .then(
                // 液态取消描边（底栏同款玻璃靠边缘高光分轮廓）；
                // 高斯/关闭 Miuix 2dp 文字色描边，经典 1dp 25% alpha
                if (liquid) Modifier else Modifier.border(
                    width = if (hyper) 2.dp else 1.dp,
                    color = if (hyper) MiuixTheme.colorScheme.onSurface
                    else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.25f),
                    shape = boxShape,
                )
            )
            .clickable { onClick() },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(boxH)
                .padding(
                    start = if (hyper) 20.dp else 16.dp,
                    end = if (hyper) 6.dp else if (showFunnel) 6.dp else 5.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hyper) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = if (displayText.isBlank()) MiuixTheme.colorScheme.onSurface.copy(alpha = placeholderAlpha)
                    else MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(if (boxH >= 56.dp) 24.dp else 20.dp),
                )
                Spacer(Modifier.size(8.dp))
            }
            Text(
                text = displayText.ifBlank { if (hyper) "搜网盘 / 磁力" else "搜索资源" },
                fontSize = fontSize,
                color = if (displayText.isBlank()) MiuixTheme.colorScheme.onSurface.copy(alpha = placeholderAlpha)
                else MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (showSearchButton && hyper) {
                // Miuix：框内右侧黑色胶囊按钮，上下各留 6dp（深色反白走 primary/onPrimary）
                Box(
                    modifier = Modifier.height(boxH - 12.dp)
                        .clip(RoundedCornerShape(percent = 50))
                        .background(MiuixTheme.colorScheme.primary)
                        .padding(horizontal = 28.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "搜索",
                        fontSize = fontSize,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onPrimary,
                    )
                }
            } else if (showSearchButton) {
                Box(
                    modifier = Modifier.size(btnSize)
                        .clip(CircleShape)
                        .background(MiuixTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = "搜索",
                        tint = MiuixTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(iconSize),
                    )
                }
            } else if (showFunnel) {
                // 漏斗自己消费点击（开筛选），不触发外层 onClick（进搜索页）
                Box(
                    modifier = Modifier.size(32.dp)
                        .clip(CircleShape)
                        .clickable { onFunnelClick() },
                    contentAlignment = Alignment.Center,
                ) {
                    FunnelIcon(
                        tint = if (funnelActive) MiuixTheme.colorScheme.primary
                        else MiuixTheme.colorScheme.secondary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}
