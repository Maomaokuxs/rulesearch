package com.rulesearch.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rulesearch.app.SearchViewModel
import com.rulesearch.app.GlassEffect
import com.rulesearch.app.UiStyle
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Contacts
import top.yukonga.miuix.kmp.icon.extended.FavoritesFill
import top.yukonga.miuix.kmp.icon.extended.Search
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 底部 dock 标签页：搜索 / 收藏 / 我的，tab 点击淡出滑出 + 滑入淡入切换，横滑保留滑动。 */
@Composable
fun AppRoot(
    vm: SearchViewModel = viewModel(),
    initialKeyword: String? = null,
    autoOpenDialog: Boolean = false,
    clipboardLink: String? = null,
    onClipboardConsumed: () -> Unit = {},
) {
    // 0=搜索，1=收藏，2=我的
    val pagerState = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    // tab 切换过渡：淡出 + 向目标方向轻移 -> 瞬间跳页（不经过中间页）-> 反向滑入 + 淡入，
    // FastOutSlowIn 缓动；从当前值起动画，快速连点取消前一个也不跳变
    var pageAlpha by remember { mutableStateOf(1f) }
    var pageOffsetX by remember { mutableStateOf(0f) }
    val slidePx = with(LocalDensity.current) { 28.dp.toPx() }
    var fadeJob by remember { mutableStateOf<Job?>(null) }
    fun goTab(i: Int) {
        if (pagerState.currentPage == i) return
        fadeJob?.cancel()
        // 方向约定：目标索引更大 → 新页从右侧滑入（旧页向左滑出）；目标索引更小 → 新页从左侧滑入（旧页向右滑出）
        val dir = if (i > pagerState.currentPage) -1f else 1f
        fadeJob = scope.launch {
            // 出场：160ms 淡出 + 向目标方向滑出
            coroutineScope {
                launch { Animatable(pageAlpha).animateTo(0f, tween(160, easing = FastOutSlowInEasing)) { pageAlpha = value } }
                launch { Animatable(pageOffsetX).animateTo(slidePx * dir, tween(160, easing = FastOutSlowInEasing)) { pageOffsetX = value } }
            }
            pagerState.scrollToPage(i)
            pageOffsetX = -slidePx * dir
            // 入场：240ms 从反方向滑入 + 淡入
            coroutineScope {
                launch { Animatable(0f).animateTo(1f, tween(240, easing = FastOutSlowInEasing)) { pageAlpha = value } }
                launch { Animatable(-slidePx * dir).animateTo(0f, tween(240, easing = FastOutSlowInEasing)) { pageOffsetX = value } }
            }
        }
    }

    // 非搜索页按返回：回到搜索页
    BackHandler(enabled = pagerState.currentPage != 0) {
        vm.clearResults()
        goTab(0)
    }

    // 启动时静默自动检查更新（开关与提醒规则在 VM 内判断）
    LaunchedEffect(Unit) { vm.autoCheckOnStartup() }

    // 首页零规则提示请求打开规则商店：切到“我的”页，MineTab 再打开商店子页
    LaunchedEffect(vm.openStoreRequest) {
        if (vm.openStoreRequest > 0) goTab(2)
    }

    val hyper = LocalUiStyle.current == UiStyle.HYPER

    // 三个标签页内容（经典 / Miuix 共用，容器不同）
    val pagerContent: @Composable () -> Unit = {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = pageAlpha; translationX = pageOffsetX },
        ) { page ->
            when (page) {
                0 -> SearchTab(
                    vm = vm,
                    initialKeyword = initialKeyword,
                    autoOpenDialog = autoOpenDialog,
                )
                1 -> FavoritesTab(vm = vm)
                else -> MineTab(vm = vm)
            }
        }
    }

    // 玻璃效果联动底栏形态：Miuix 且未关闭时悬浮胶囊，关闭时贴底实心；经典不受影响
    val floatingBar = hyper && vm.glassEffect != GlassEffect.OFF
    if (floatingBar) {
        // Miuix：内容铺满全屏从悬浮胶囊栏下滚过，栏浮在内容之上；
        // 各滚动列表底部留白读 LocalFloatingBarInset（栏高 + 距底 + 导航栏内边距 + 间隙）。
        val navBottom = with(LocalDensity.current) {
            WindowInsets.navigationBars.getBottom(this).toDp()
        }
        val hazeState = rememberHazeState()
        CompositionLocalProvider(LocalFloatingBarInset provides 110.dp + navBottom) {
            Box(modifier = Modifier.fillMaxSize().background(pageBackground())) {
                // 页面内容作为毛玻璃的模糊源，胶囊栏实时模糊身后滚过的内容
                Box(modifier = Modifier.fillMaxSize().hazeSource(hazeState)) {
                    pagerContent()
                }
                FloatingCapsuleBar(
                    hazeState = hazeState,
                    // LIQUID 本批先按 BLUR 显示，折射着色器下一步在此分支接入
                    liquid = vm.glassEffect == GlassEffect.LIQUID,
                    selected = pagerState.currentPage,
                    onSelect = { i ->
                        if (i == 0) vm.clearResults()
                        goTab(i)
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    } else {
        // 经典（简约样式）与 Miuix 玻璃关闭：贴底实心底栏，布局保持原样。
        // Scaffold 默认 containerColor 是 surface（浅色白），而页面背景是 pageBackground()（浅色 #F2F3F5），
        // 状态栏后面会露出一道白条；统一成 pageBackground() 让状态栏与页面同色。
        Scaffold(
            containerColor = pageBackground(),
            bottomBar = {
                Column {
                    if (!hyper) {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(0.5.dp)
                                .background(MiuixTheme.colorScheme.secondary.copy(alpha = 0.15f)),
                        )
                    }
                    NavigationBar(
                        color = pageBackground(),
                        showDivider = !hyper,
                    ) {
                        val navColors = top.yukonga.miuix.kmp.basic.NavigationBarDefaults.navigationBarItemColors(
                            selectedContentColor = MiuixTheme.colorScheme.primary,
                            unselectedContentColor = MiuixTheme.colorScheme.secondary,
                        )
                        NavigationBarItem(
                            selected = pagerState.currentPage == 0,
                            onClick = { vm.clearResults(); goTab(0) },
                            icon = if (hyper) MiuixIcons.Demibold.Search else Icons.Filled.Search,
                            label = "搜索",
                            colors = navColors,
                        )
                        NavigationBarItem(
                            selected = pagerState.currentPage == 1,
                            onClick = { goTab(1) },
                            icon = if (hyper) MiuixIcons.Demibold.FavoritesFill else Icons.Filled.FavoriteBorder,
                            label = "收藏",
                            colors = navColors,
                        )
                        NavigationBarItem(
                            selected = pagerState.currentPage == 2,
                            onClick = { goTab(2) },
                            icon = if (hyper) MiuixIcons.Demibold.Contacts else Icons.Filled.Person,
                            label = "我的",
                            colors = navColors,
                        )
                    }
                }
            },
        ) { padding ->
            Box(modifier = Modifier.padding(padding)) {
                pagerContent()
            }
        }
    }

    // 更新弹窗（根部宿主，启动自动检查命中时任何页面可弹）
    UpdateDialogHost(vm = vm)

    // 剪贴板嗅探到链接：弹窗询问是否打开
    if (clipboardLink != null) {
        ClipboardLinkDialog(
            link = clipboardLink,
            onDismiss = onClipboardConsumed,
        )
    }
}

/**
 * Miuix 悬浮胶囊底栏（A 案）：居中胶囊，选中项 primary 胶囊底在标签间滑动，
 * 毛玻璃半透明底（Haze 背景模糊）+ 半透明白描边 + 柔和阴影，内容从栏下滚过。
 */
@Composable
private fun FloatingCapsuleBar(
    hazeState: dev.chrisbanes.haze.HazeState,
    @Suppress("UNUSED_PARAMETER") liquid: Boolean,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tabs = listOf(
        MiuixIcons.Demibold.Search to "搜索",
        MiuixIcons.Demibold.FavoritesFill to "收藏",
        MiuixIcons.Demibold.Contacts to "我的",
    )
    val tabWidth = 86.dp
    // 选中胶囊滑动：弹簧跟随当前标签
    val pillOffset by animateDpAsState(
        targetValue = tabWidth * selected,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "capsulePill",
    )
    val dark = LocalIsDark.current
    // 毛玻璃：半透明主题色 tint 压在模糊层上；低版本无模糊时 Haze 回退近不透明底
    val cardBg = cardBackground()
    val blurStyle = remember(dark, cardBg) {
        HazeBlurStyle {
            blurRadius(20.dp)
            noiseFactor(0.04f)
            backgroundColor(Color.Transparent)
            colorEffects(
                listOf(
                    HazeColorEffect.tint(
                        cardBg.copy(alpha = if (dark) 0.72f else 0.82f),
                    ),
                ),
            )
            fallbackColorEffect(
                HazeColorEffect.tint(cardBg.copy(alpha = 0.94f)),
            )
        }
    }
    Box(
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = 22.dp)
            .shadow(elevation = 16.dp, shape = CircleShape)
            .clip(CircleShape)
            .hazeBlur(
                input = HazeInput.Sources(hazeState),
                style = blurStyle,
            )
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = if (dark) 0.16f else 0.65f),
                shape = CircleShape,
            )
            .padding(8.dp),
    ) {
        // 选中底胶囊（在标签行下方滑动）
        Box(
            modifier = Modifier
                .offset(x = pillOffset)
                .width(tabWidth)
                .height(52.dp)
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.primary),
        )
        Row {
            tabs.forEachIndexed { i, (icon, label) ->
                val isSelected = i == selected
                val contentColor by animateColorAsState(
                    targetValue = if (isSelected) {
                        MiuixTheme.colorScheme.onPrimary
                    } else {
                        MiuixTheme.colorScheme.secondary
                    },
                    label = "capsuleTabColor",
                )
                Column(
                    modifier = Modifier
                        .width(tabWidth)
                        .height(52.dp)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = contentColor,
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        text = label,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                    )
                }
            }
        }
    }
}

/** 剪贴板链接提示弹窗。 */
@Composable
private fun ClipboardLinkDialog(link: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val isMagnet = link.startsWith("magnet:", ignoreCase = true)
    var showNoDl by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
            insideMargin = PaddingValues(20.dp),
        ) {
            Text(
                text = "检测到剪贴板链接",
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
            )
            Text(
                text = link,
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.secondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            ) {
                Button(
                    onClick = onDismiss,
                ) {
                    Text("忽略")
                }
                Button(
                    onClick = {
                        if (openLink(context, link) { showNoDl = true }) {
                            onDismiss()
                        }
                    },
                ) {
                    Text(if (isMagnet) "用下载器打开" else "打开链接")
                }
            }
        }
    }

    if (showNoDl) {
        NoDownloaderDialog(
            link = link,
            onDismiss = {
                showNoDl = false
                onDismiss()
            },
        )
    }
}
