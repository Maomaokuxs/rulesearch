package com.rulesearch.app.ui

import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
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
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Contacts
import top.yukonga.miuix.kmp.icon.extended.FavoritesFill
import top.yukonga.miuix.kmp.icon.extended.ListView
import top.yukonga.miuix.kmp.icon.extended.Search
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 多选时借用悬浮胶囊的功能动作：图标 + 文字，primary 为主按钮（实心色块）。 */
enum class CapsuleActionKind { NORMAL, PRIMARY, DANGER }
data class CapsuleAction(
    val label: String,
    val icon: ImageVector? = null,
    val enabled: Boolean = true,
    val kind: CapsuleActionKind = CapsuleActionKind.NORMAL,
    val onClick: () -> Unit,
)
/** 多选胶囊内容；signature 含选中集与按钮状态，相同则不重复注册（防重组循环）。 */
data class CapsuleSelection(
    val signature: String,
    val countText: String,
    val actions: List<CapsuleAction>,
    val onExit: () -> Unit,
)
class CapsuleBarState {
    var selection by mutableStateOf<CapsuleSelection?>(null)
        private set
    private var owner: Any? = null
    fun update(o: Any, s: CapsuleSelection?) {
        if (s != null) {
            if (owner == o && selection?.signature == s.signature) return
            owner = o; selection = s
        } else if (owner == o) {
            owner = null; selection = null
        }
    }
}
val LocalCapsuleBar = compositionLocalOf<CapsuleBarState?> { null }

/** 当前标签页是否在前台：三页全保活时门控各页 BackHandler/多选胶囊，防串页。 */
val LocalPageActive = compositionLocalOf { true }

/**
 * 页面多选时把功能注册到悬浮胶囊（仅悬浮模式生效，经典/贴底时胶囊不接管，
 * 页面保留自己的操作栏）。页面销毁或退出多选自动注销，胶囊恢复三标签。
 */
@Composable
fun RegisterCapsuleSelection(active: Boolean, selection: CapsuleSelection?) {
    val state = LocalCapsuleBar.current ?: return
    val owner = remember { Any() }
    val pageActive = LocalPageActive.current
    SideEffect { state.update(owner, if (active && pageActive) selection else null) }
    DisposableEffect(state) { onDispose { state.update(owner, null) } }
}

/** 底部 dock 标签页：搜索 / 收藏 / 我的，tab 点击淡出滑出 + 滑入淡入切换，横滑保留滑动。 */
@Composable
fun AppRoot(
    vm: SearchViewModel = viewModel(),
    initialKeyword: String? = null,
    onInitialKeywordConsumed: () -> Unit = {},
    autoOpenDialog: Boolean = false,
) {
    // 0=搜索，1=收藏，2=我的；浏览独立显示时 2=浏览、3=我的（底栏四项）
    val pagerState = rememberPagerState(
        pageCount = { if (vm.browseStandalone) 4 else 3 },
    )
    val scope = rememberCoroutineScope()
    // tab 切换过渡：淡出 + 向目标方向轻移 -> 瞬间跳页（不经过中间页）-> 反向滑入 + 淡入，
    // FastOutSlowIn 缓动；从当前值起动画，快速连点取消前一个也不跳变
    var pageAlpha by remember { mutableStateOf(1f) }
    var pageOffsetX by remember { mutableStateOf(0f) }
    val slidePx = with(LocalDensity.current) { 28.dp.toPx() }
    var fadeJob by remember { mutableStateOf<Job?>(null) }
    // 二级页打开期间锁一级 Pager：mineSecondaryOpen 会在退出动画开始就
    // 提前置 false 让底栏同步滑入，不能拿它当锁（动画中途横滑/点底栏
    // 就能切到收藏/搜索，二级页还挂在我的页上）。锁状态只认页面本身
    // 是否还在：进二级页上锁，真正回到菜单才解锁。搜索页同理。
    var minePagerLocked by remember { mutableStateOf(false) }
    var searchPageOpen by remember { mutableStateOf(false) }
    val secondaryLocked = minePagerLocked || searchPageOpen
    fun goTab(i: Int) {
        // 二级页打开时禁止切一级标签（底栏退出动画中途已露出，点按也挡）
        if (minePagerLocked || searchPageOpen) return
        if (pagerState.currentPage == i) return
        fadeJob?.cancel()
        // 方向约定：目标索引更大 → 新页从右侧滑入（旧页向左滑出）；目标索引更小 → 新页从左侧滑入（旧页向右滑出）
        val dir = if (i > pagerState.currentPage) -1f else 1f
        fadeJob = scope.launch {
            // 出场：80ms 淡出 + 向目标方向滑出
            coroutineScope {
                launch { Animatable(pageAlpha).animateTo(0f, tween(80, easing = FastOutSlowInEasing)) { pageAlpha = value } }
                launch { Animatable(pageOffsetX).animateTo(slidePx * dir, tween(80, easing = FastOutSlowInEasing)) { pageOffsetX = value } }
            }
            pagerState.scrollToPage(i)
            pageOffsetX = -slidePx * dir
            // 入场：140ms 从反方向滑入 + 淡入
            coroutineScope {
                launch { Animatable(0f).animateTo(1f, tween(140, easing = FastOutSlowInEasing)) { pageAlpha = value } }
                launch { Animatable(-slidePx * dir).animateTo(0f, tween(140, easing = FastOutSlowInEasing)) { pageOffsetX = value } }
            }
        }
    }

    // 兰花底栏生长动画（2026-12-23 用户定）：连点同一底栏按钮 3 次
    // 开始慢慢生长（120 帧约 8 秒），播完停在开满状态；再连点重播。
    var orchidFrame by remember { mutableIntStateOf(-1) }
    val toastContext = LocalContext.current
    var orchidJob by remember { mutableStateOf<Job?>(null) }
    val orchidCache = remember { OrchidFrameCache() }
    var lastTabClickIndex by remember { mutableIntStateOf(-1) }
    var lastTabClickTime by remember { mutableStateOf(0L) }
    var tabClickStreak by remember { mutableIntStateOf(0) }
    fun registerTabClick(i: Int) {
        val now = System.currentTimeMillis()
        tabClickStreak = if (i == lastTabClickIndex &&
            now - lastTabClickTime < 900L
        ) {
            tabClickStreak + 1
        } else {
            1
        }
        lastTabClickIndex = i
        lastTabClickTime = now
        if (tabClickStreak >= 5) {
            tabClickStreak = 0
            orchidJob?.cancel()
            // 开满后再连点五次倒放消失，否则正放生长
            val reverse = orchidFrame >= ORCHID_FRAME_COUNT - 1
            // 气泡用应用内既有 Toast（复制成功/已是最新版本同款），
            // 不用更新弹窗玻璃卡（2026-12-28 用户定）
            if (!reverse) Toast.makeText(
                toastContext, "送你的小花花🌸", Toast.LENGTH_SHORT,
            ).show()
            orchidJob = scope.launch {
                if (reverse) {
                    for (f in ORCHID_FRAME_COUNT - 1 downTo 0) {
                        orchidFrame = f
                        delay(66)
                    }
                    orchidFrame = -1
                } else {
                    for (f in 0 until ORCHID_FRAME_COUNT) {
                        orchidFrame = f
                        delay(66)
                    }
                }
            }
        }
    }

    // 非搜索页按返回：回到搜索页
    // 二级页打开时返回归二级页自己处理，这里不抢（否则退出动画中途
    // 内层 handler 失效的一帧会把人送回搜索页）
    BackHandler(enabled = pagerState.currentPage != 0 && !minePagerLocked && !searchPageOpen) {
        // 只回搜索页不清结果：结果还在，点底栏“搜索”才清（既定口径）
        goTab(0)
    }

    // 启动时静默自动检查更新（开关与提醒规则在 VM 内判断）
    LaunchedEffect(Unit) { vm.autoCheckOnStartup(); vm.checkAnnouncementOnStartup() }

    // 首页零规则提示请求打开规则商店：切到“我的”页，MineTab 再打开商店子页
    LaunchedEffect(vm.openStoreRequest) {
        if (vm.openStoreRequest > 0) goTab(if (vm.browseStandalone) 3 else 2)
    }

    // 独立浏览开关切换时「我的」索引 2↔3：当前在我的页（含外观设置里拨开关）
    // 时跟随平移，不把人踢到浏览页；关独立恢复三标签切换形态。
    var prevStandalone by remember { mutableStateOf(vm.browseStandalone) }
    LaunchedEffect(vm.browseStandalone) {
        if (vm.browseStandalone != prevStandalone) {
            val was = prevStandalone
            prevStandalone = vm.browseStandalone
            if (!was && pagerState.currentPage == 2) pagerState.scrollToPage(3)
            if (was && pagerState.currentPage == 3) pagerState.scrollToPage(2)
        }
    }

    val context = LocalContext.current
    val hyper = LocalUiStyle.current == UiStyle.HYPER
    val landscape = LocalConfiguration.current.screenWidthDp >
        LocalConfiguration.current.screenHeightDp
    // 玻璃效果联动底栏形态：Miuix 且未关闭时悬浮胶囊，关闭时贴底实心；经典不受影响
    val floatingBar = hyper && vm.glassEffect != GlassEffect.OFF
    val hazeState = rememberHazeState()
    // 多选借用胶囊：页面注册动作到这里，胶囊内容切换为多选功能栏
    val capsuleState = remember { CapsuleBarState() }
    // Mine secondary/tertiary page open: bottom bar only on primary pages.
    // Multi-select capsule actions still show (selection != null).
    var mineSecondaryOpen by remember { mutableStateOf(false) }
    // 我的二级页进/退过渡中冻结底栏玻璃采样（同切页/搜索口径）
    var mineTransitioning by remember { mutableStateOf(false) }
    // 液态玻璃：折射着色器要 Android 13+（AGSL），以下自动回退毛玻璃
    val liquidGlass = floatingBar && vm.glassEffect == GlassEffect.LIQUID &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    // 玻璃采样冻结：仅搜索 loading 期冻结（结果涌现抢帧，底栏走压层）。
    // 切页淡出期液态/高斯都不冻结：液态冻结会从真折射（tint 约 14%）
    // 跳成 45-50% 平压层再跳回、点标签必闪；高斯冻结压层 alpha 虽与
    // tint 同档（底栏 0.72/0.82），但真采样是 tint 叠在模糊内容+噪点
    // 之上，冻结平压层叠的是页面底色，收藏→我的时胶囊下内容不同，
    // 有效透明度照样跳变（均为 2026-12-19 用户实证）。切页保持真采样
    // （同我的二级页进/退口径），220ms 过渡不省这点帧。
    val samplingFrozen = vm.loading
    val pageBg = pageBackground()
    val liquidBackdrop = rememberLayerBackdrop {
        drawRect(pageBg)
        drawContent()
    }
    val navBottom = with(LocalDensity.current) {
        WindowInsets.navigationBars.getBottom(this).toDp()
    }
    // 贴底实心栏的实测高度：内容区底部 padding 避开它（悬浮时为 0，内容从栏下滚过）。
    // 初值按 NavigationBar 固定高 64dp + 导航栏估算，启动贴底模式时内容
    // padding 不从 0 跳到实测值（整体闪一下）；实测回来只微调。
    val density0 = LocalDensity.current
    var solidBarHeightPx by remember {
        mutableIntStateOf(with(density0) { (64.5.dp + navBottom).roundToPx() })
    }
    val solidBarHeight = with(density0) { solidBarHeightPx.toDp() }
    // 悬浮/贴底切换时底部 inset 动画过渡，不瞬跳：瞬跳会让锚底的搜索框、
    // 列表底部留白整块跳位，看着像底栏整体闪烁（2026-12-19 用户实证：
    // 开关页不显示底栏感知不到，直接切换/刚启动就闪）。两路同规格同
    // 时长，总底部留白平滑增减；启动时初值即目标，不播动画。
    val floatingInset by animateDpAsState(
        targetValue = when {
            landscape -> 24.dp
            floatingBar -> 110.dp + navBottom
            else -> 0.dp
        },
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "floatingInset",
    )
    val sideInset by animateDpAsState(
        targetValue = if (landscape && !mineSecondaryOpen) {
            if (floatingBar) 96.dp else 88.dp
        } else {
            0.dp
        },
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "sideInset",
    )
    val solidInset by animateDpAsState(
        targetValue = if (floatingBar || landscape) 0.dp else solidBarHeight,
        animationSpec = tween(300, easing = FastOutSlowInEasing),
        label = "solidInset",
    )

    // 统一骨架：两种底栏形态共用同一组合结构，只换底栏组件与内容 padding，
    // 切换玻璃效果/样式时页面组合不销毁，当前标签与二级页状态不重置。
    // 默认文字色统一在根部提供：MiuixTheme(colors=) 重载不提供 LocalContentColor，
    // 以前靠 Scaffold 内部 Surface 提供，去掉 Scaffold 后没设 color 的 Text 深色下变黑。
    CompositionLocalProvider(
        LocalFloatingBarInset provides floatingInset,
        LocalLandscape provides landscape,
        LocalCapsuleBar provides capsuleState,
        // 全局玻璃适配：仅 Miuix 提供采样源；经典与开关关闭时组件回原实心
        LocalGlass provides if (hyper) {
            GlassState(
                effect = vm.glassEffect,
                global = vm.glassGlobal,
                hazeState = hazeState,
                backdrop = liquidBackdrop,
                frozen = samplingFrozen,
            )
        } else {
            GlassState()
        },
        LocalHasBackground provides (vm.backgroundImage != null),
        LocalContentColor provides MiuixTheme.colorScheme.onBackground,
        androidx.compose.material3.LocalContentColor provides MiuixTheme.colorScheme.onBackground,
    ) {
        Box(modifier = Modifier.fillMaxSize().background(pageBackground())) {
            Box(
                modifier = Modifier.fillMaxSize()
                    // 页面内容作为玻璃的采样源：毛玻璃走 Haze，液态走 Backdrop 录制层
                    .then(
                        when {
                            // 冻结期摘采样源（口径见 samplingFrozen 定义）：
                            // 仅搜索 loading 冻结，切页淡出液态/高斯都
                            // 保持真采样防标签点击闪烁/透明度跳变。
                            // 我的二级页进/退不冻结：冻结时胶囊切透明
                            // 压层，底栏按钮还在、背景像没了（2026-12-19
                            // 用户实证），保持真采样随按钮一起进出。
                            samplingFrozen -> Modifier
                            liquidGlass -> Modifier.layerBackdrop(liquidBackdrop)
                            // 非悬浮底栏多选胶囊走高斯真采样：采样源恒挂，
                            // 否则胶囊无源透明、滚动时闪烁（2026-12-23）
                            else -> Modifier.hazeSource(hazeState)
                        },
                    ),
            ) {
                // 背景图画进采样层：液态胶囊折射/高斯模糊采到的才是图本身，
                // 画在层外时透明区采样为黑、胶囊全黑。fillMaxSize 真全屏，
                // 状态栏与底部导航区都盖满，上下无白边（2026-12-15 修）。
                // 必须 requiredHeight：height 会被父约束钳到屏高，再 offset 上移
                // 96dp 就在底部露 96dp 根层底色条带（染色实证，悬浮胶囊下白条）。
                val bgExtend = Modifier.fillMaxWidth()
                    .requiredHeight(LocalConfiguration.current.screenHeightDp.dp + 192.dp)
                    .offset(y = (-96).dp)
                Box(
                    modifier = bgExtend
                        .background(pageBackground())
                )
                vm.backgroundImage?.let { path ->
                    val bmp = androidx.compose.runtime.remember(path, vm.backgroundVersion) {
                        BackgroundBitmapCache.get(path, vm.backgroundVersion)
                    }
                    if (bmp != null) {
                        androidx.compose.foundation.Image(
                            bitmap = bmp,
                            contentDescription = null,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = bgExtend,
                        )
                        Box(
                            modifier = bgExtend
                                .background(
                                    pageBackground().copy(alpha = vm.backgroundMask)
                                )
                        )
                    }
                }
                // Pager 必须真全屏：statusBarsPadding 放在这里会把页 bounds
                // 压到状态栏下，二级页 offset 延展到状态栏区仍被页裁切，
                // 状态栏区只剩全局背景层（2026-12-15 染色实证：通知栏红色）。
                // insets padding 下放到各标签页内部，一级页位置不变。
                Box(
                    modifier = Modifier.fillMaxSize().padding(start = sideInset),
                ) {
                HorizontalPager(
                    state = pagerState,
                    // 三页全保活：切页不重组整页，玻璃采样不重建，切页跟手
                    beyondViewportPageCount = 2,
                    // 多选借用胶囊期间锁横滑，免得滑走后胶囊还停在多选功能；
                    // 结果页网盘子页时锁外层，左滑先切磁力子页，到磁力再
                    // 左滑才切标签（去掉搜索页动画容器后外层抢走横滑）
                    userScrollEnabled = capsuleState.selection == null &&
                        !secondaryLocked &&
                        !(vm.searched && vm.selectedTab == 0),
                    modifier = Modifier.fillMaxSize()
                        .graphicsLayer { alpha = pageAlpha; translationX = pageOffsetX },
                ) { page ->
                  CompositionLocalProvider(
                    LocalPageActive provides (pagerState.currentPage == page),
                  ) {
                    when (page) {
                        0 -> Box(
                            modifier = Modifier.fillMaxSize()
                                .statusBarsPadding()
                                .padding(bottom = solidInset),
                        ) {
                            SearchTab(
                                vm = vm,
                                onSearchPageChange = { searchPageOpen = it },
                                initialKeyword = initialKeyword,
                                onInitialKeywordConsumed = onInitialKeywordConsumed,
                                autoOpenDialog = autoOpenDialog,
                            )
                        }
                        1 -> Box(
                            modifier = Modifier.fillMaxSize()
                                .statusBarsPadding()
                                .padding(bottom = solidInset),
                        ) {
                            FavoritesTab(
                                vm = vm,
                                browsePage = if (vm.browseStandalone) false else null,
                            )
                        }
                        2 -> if (vm.browseStandalone) {
                            Box(
                                modifier = Modifier.fillMaxSize()
                                    .statusBarsPadding()
                                    .padding(bottom = solidInset),
                            ) {
                                FavoritesTab(vm = vm, browsePage = true)
                            }
                        } else {
                            MineTab(
                                vm = vm,
                                bottomInset = solidInset,
                                onSecondaryChange = { mineSecondaryOpen = it },
                                onPagerLockChange = { minePagerLocked = it },
                                onTransitionChange = { mineTransitioning = it },
                            )
                        }
                        // 我的：菜单在内部垫 insets，二级页整页盖满含状态栏区
                        else -> MineTab(
                            vm = vm,
                            bottomInset = solidInset,
                            onSecondaryChange = { mineSecondaryOpen = it },
                            onPagerLockChange = { minePagerLocked = it },
                            onTransitionChange = { mineTransitioning = it },
                        )
                    }
                  }
                }
                }
            }
            AnimatedVisibility(
                // 二级页隐藏底栏，但悬浮模式多选借用胶囊必须能调出：
                // 足迹/规则管理/商店/过滤都在二级页，隐藏会让多选无栏可用。
                // 非悬浮模式多选走下方独立覆盖层，底栏保持隐藏。
                visible = !mineSecondaryOpen ||
                    (floatingBar && capsuleState.selection != null),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(
                    if (landscape) Alignment.BottomStart else Alignment.BottomCenter
                ),
            ) {
            if (floatingBar) {
                FloatingCapsuleBar(
                    vertical = landscape,
                    hazeState = hazeState,
                    liquidBackdrop = liquidBackdrop,
                    liquid = liquidGlass,
                    glassFrozen = samplingFrozen,
                    selected = pagerState.currentPage,
                    selection = capsuleState.selection,
                    browseMode = vm.browseMode,
                    browseStandalone = vm.browseStandalone,
                    onSelect = { i ->
                        if (!secondaryLocked) {
                            registerTabClick(i)
                            if (i == 0) vm.clearResults()
                            goTab(i)
                        }
                    },
                )
            } else if (landscape) {
                // 横屏经典：贴边侧栏
                ClassicSideRail(
                    hyper = hyper,
                    browseMode = vm.browseMode,
                    browseStandalone = vm.browseStandalone,
                    selected = pagerState.currentPage,
                    onSelect = { i ->
                        if (!secondaryLocked) {
                            registerTabClick(i)
                            if (i == 0) vm.clearResults()
                            goTab(i)
                        }
                    },
                )
            } else {
                // 经典（简约样式）与 Miuix 玻璃关闭：贴底实心底栏，形态保持原样
                Column(
                    modifier = Modifier.fillMaxWidth()
                        // 贴底栏恒画底色背景（有背景图也不透明，
                        // 否则栏与背景图融成一片看不到栏，2026-12-15 用户反馈）；
                        // 悬浮胶囊模式不画条带，背景图透满底部。
                        .background(pageBackground())
                        .onSizeChanged { solidBarHeightPx = it.height },
                ) {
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
                            onClick = { if (!secondaryLocked) { registerTabClick(0); vm.clearResults(); goTab(0) } },
                            icon = if (hyper) MiuixIcons.Demibold.Search else Icons.Filled.Search,
                            label = "搜索",
                            colors = navColors,
                        )
                        NavigationBarItem(
                            selected = pagerState.currentPage == 1,
                            onClick = { registerTabClick(1); goTab(1) },
                            icon = if (vm.browseMode && !vm.browseStandalone) {
                                if (hyper) MiuixIcons.ListView else Icons.AutoMirrored.Filled.List
                            } else if (hyper) {
                                MiuixIcons.Demibold.FavoritesFill
                            } else {
                                Icons.Filled.FavoriteBorder
                            },
                            label = if (vm.browseMode && !vm.browseStandalone) "浏览" else "收藏",
                            colors = navColors,
                        )
                        if (vm.browseStandalone) {
                            NavigationBarItem(
                                selected = pagerState.currentPage == 2,
                                onClick = { registerTabClick(2); goTab(2) },
                                icon = if (hyper) MiuixIcons.ListView
                                    else Icons.AutoMirrored.Filled.List,
                                label = "浏览",
                                colors = navColors,
                            )
                        }
                        NavigationBarItem(
                            selected = pagerState.currentPage ==
                                if (vm.browseStandalone) 3 else 2,
                            onClick = {
                                val i = if (vm.browseStandalone) 3 else 2
                                registerTabClick(i); goTab(i)
                            },
                            icon = if (hyper) MiuixIcons.Demibold.Contacts else Icons.Filled.Person,
                            label = "我的",
                            colors = navColors,
                        )
                    }
                }
            }
            }
            // 非悬浮多选胶囊：独立覆盖层，贴底栏/侧栏常驻不被换掉；
            // 静态高斯压层不实时采样，列表滚动时胶囊不跟随运动/闪烁。
            var lastOverlaySelection by remember { mutableStateOf<CapsuleSelection?>(null) }
            if (capsuleState.selection != null) lastOverlaySelection = capsuleState.selection
            AnimatedVisibility(
                visible = !floatingBar && capsuleState.selection != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(
                    if (landscape) Alignment.BottomStart else Alignment.BottomCenter
                ).padding(
                    // 横屏按边栏实际宽84dp锚定：有边栏贴近边栏右缘，
                    // 二级页无边栏往左贴边（胶囊内自带16dp边距）；
                    // 竖屏贴近贴底栏上沿（扣胶囊内22dp+导航栏边距）
                    start = if (!landscape) 0.dp else if (mineSecondaryOpen) 0.dp else 76.dp,
                    bottom = if (landscape) 0.dp else solidBarHeight - 14.dp - navBottom,
                ),
            ) {
                FloatingCapsuleBar(
                    vertical = landscape,
                    hazeState = hazeState,
                    liquidBackdrop = liquidBackdrop,
                    liquid = false,
                    glassFrozen = true,
                    selected = pagerState.currentPage,
                    selection = lastOverlaySelection,
                    browseMode = vm.browseMode,
                    browseStandalone = vm.browseStandalone,
                    onSelect = { },
                )
            }
            // 兰花生长覆盖层：底线对齐真实底栏上沿，宽按底栏实际宽适配；
            // 悬浮胶囊沿弧线弯曲，贴底栏沿直线。不挡触摸（无 clickable，
            // 尺寸只占花枝区）。
            if (!landscape && orchidFrame >= 0 &&
                (!mineSecondaryOpen || capsuleState.selection != null)
            ) {
                val screenW = LocalConfiguration.current.screenWidthDp.dp
                val capsuleW = if (capsuleState.selection != null) {
                    screenW - 32.dp
                } else {
                    if (vm.browseStandalone) 320.dp else 274.dp
                }
                // 花图宽度等底栏宽：悬浮等胶囊宽，贴底等屏宽
                val orchidW = if (floatingBar) capsuleW else screenW
                val orchidH = orchidW * ORCHID_ASPECT
                val baselineFromBottom = orchidH * (1f - ORCHID_BASELINE_FRACTION)
                val barTopFromBottom = if (floatingBar) {
                    22.dp + 68.dp + navBottom
                } else {
                    solidBarHeight
                }
                OrchidBarFrame(
                    frame = orchidFrame,
                    width = orchidW,
                    arcRadiusDp = if (floatingBar) 34f else 0f,
                    cache = orchidCache,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .offset(
                            x = 0.dp,
                            y = -(barTopFromBottom - baselineFromBottom),
                        )
                        .size(width = orchidW, height = orchidH),
                )
            }
        // 公告底部小卡片：延迟出现、不挡操作，看过一次不再弹（VM 内记已看）
        AnimatedVisibility(
            visible = vm.announcement != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
                .padding(
                    start = if (landscape) sideInset + 16.dp else 16.dp,
                    end = 16.dp,
                    bottom = (if (floatingBar && !landscape) 104.dp else 88.dp) + navBottom,
                ),
        ) {
            vm.announcement?.let { ann ->
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .shadow(16.dp, RoundedCornerShape(24.dp))
                        .clip(RoundedCornerShape(24.dp))
                        .background(cardBackground())
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                ) {
                    Text(text = ann.title, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = ann.content,
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.secondary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        if (!ann.important) Box(
                            modifier = Modifier.clip(RoundedCornerShape(percent = 50))
                                .clickable { vm.dismissAnnouncement() }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = "知道了",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.secondary,
                            )
                        }
                        if (ann.type != com.rulesearch.app.AnnouncementType.TEXT) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(percent = 50))
                                    .background(MiuixTheme.colorScheme.primary)
                                    .clickable {
                                        if (ann.type ==
                                            com.rulesearch.app.AnnouncementType.LINK
                                        ) {
                                            try {
                                                context.startActivity(
                                                    android.content.Intent(
                                                        android.content.Intent.ACTION_VIEW,
                                                        android.net.Uri.parse(ann.linkUrl),
                                                    ),
                                                )
                                            } catch (e: Exception) { }
                                            vm.dismissAnnouncement()
                                        } else {
                                            vm.announcementReinstall()
                                        }
                                    }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = if (ann.type ==
                                        com.rulesearch.app.AnnouncementType.LINK
                                    ) "打开链接" else "重新下载",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MiuixTheme.colorScheme.onPrimary,
                                )
                            }
                        }
                    }
                }
            }
        }

        }

        // 更新弹窗（根部宿主，启动自动检查命中时任何页面可弹）
        UpdateDialogHost(vm = vm)

    }
}

/**
 * Miuix 悬浮胶囊底栏（A 案）：居中胶囊，选中项 primary 胶囊底在标签间滑动。
 * BLUR：毛玻璃半透明底（Haze 背景模糊）+ 半透明白描边 + 柔和阴影；
 * LIQUID：Backdrop 液态玻璃——轻模糊 + 边缘折射 + 色散 + 饱和度提升 + 高光描边，
 * 与毛玻璃一眼可分；选中胶囊 primary 色块带一点透（alpha 88%）。
 * 内容从栏下滚过。
 */
@Composable
private fun FloatingCapsuleBar(
    vertical: Boolean = false,
    hazeState: dev.chrisbanes.haze.HazeState,
    liquidBackdrop: Backdrop,
    liquid: Boolean,
    glassFrozen: Boolean = false,
    selected: Int,
    selection: CapsuleSelection?,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    browseMode: Boolean = false,
    browseStandalone: Boolean = false,
) {
    val tabs = buildList {
        add(MiuixIcons.Demibold.Search to "搜索")
        if (browseMode && !browseStandalone) {
            add(MiuixIcons.ListView to "浏览")
        } else {
            add(MiuixIcons.Demibold.FavoritesFill to "收藏")
        }
        if (browseStandalone) add(MiuixIcons.ListView to "浏览")
        add(MiuixIcons.Demibold.Contacts to "我的")
    }
    // 四项时收窄单项，胶囊总宽不超小屏
    val tabWidth = if (tabs.size > 3) 76.dp else 86.dp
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
    val density = LocalDensity.current
    // 液态玻璃 tint：比毛玻璃透得多，让折射内容透出来；文字可读性靠轻模糊兜底
    val liquidTint = cardBg.copy(alpha = if (dark) 0.17f else 0.14f)
    // 胶囊尺寸显式动画：父布局 BottomCenter 居中锚定，宽度在三标签窄宽与
    // 多选近全宽（左右各留 16dp）之间弹簧过渡，中心不动、两端对称伸长收缩。
    // 不用 animateContentSize 让内容撑宽度（锚点不对、宽度跳变）。
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val capsuleSpring = spring<androidx.compose.ui.unit.Dp>(
        dampingRatio = 0.75f,
        stiffness = Spring.StiffnessMedium,
    )
    val capsuleWidth by animateDpAsState(
        targetValue = when {
            vertical -> 68.dp
            selection != null -> screenWidth - 32.dp
            else -> tabWidth * tabs.size + 16.dp
        },
        animationSpec = capsuleSpring,
        label = "capsuleWidth",
    )
    val capsuleHeight by animateDpAsState(
        targetValue = when {
            vertical && selection != null ->
                minOf(screenHeight - 32.dp, (118 + selection.actions.size * 52).dp)
            vertical -> tabWidth * tabs.size + 16.dp
            else -> 68.dp
        },
        animationSpec = capsuleSpring,
        label = "capsuleHeight",
    )
    // 材质垫层：胶囊刚挂载（启动/贴底切悬浮）或高斯↔液态互切时，
    // 采样源首帧还没录制完，玻璃面先露空/只剩 tint，下一帧内容采样
    // 补上，整条胶囊闪一下（2026-12-19 用户实证）。垫一层同档压层
    // 盖住首帧，等两帧采样录好再 350ms 淡出，材质平滑显现不闪。
    val underlay = remember { Animatable(1f) }
    LaunchedEffect(liquid) {
        underlay.snapTo(1f)
        withFrameNanos { }
        withFrameNanos { }
        underlay.animateTo(0f, tween(350, easing = FastOutSlowInEasing))
    }
    val underlayAlpha = underlay.value
    // 标签错峰入场只在多选借用胶囊返回三标签时播；启动/形态切换重挂载
    // 时不播，否则三标签逐个 alpha 0 弹入，整条栏像闪烁（同上实证）。
    var hadSelection by remember { mutableStateOf(false) }
    if (selection != null) hadSelection = true
    Box(
        modifier = modifier
            .navigationBarsPadding()
            .padding(
                start = if (vertical) 16.dp else 0.dp,
                bottom = if (vertical) 16.dp else 22.dp,
            )
            .width(capsuleWidth)
            .height(capsuleHeight)
            .then(
                if (glassFrozen) {
                    // 切页/搜索冻结采样：压层模拟液态。液态压层不能太透，
                    // 20% 时按钮还在背景像没了（2026-12-19 用户实证），
                    // 提到约五成 + 高光描边，解冻切回真折射。
                    Modifier
                        .shadow(
                            elevation = 24.dp,
                            shape = CircleShape,
                            ambientColor = Color.Black.copy(
                                alpha = if (liquid) 0.1f else 0.16f,
                            ),
                            spotColor = Color.Black.copy(
                                alpha = if (liquid) 0.1f else 0.16f,
                            ),
                        )
                        .clip(CircleShape)
                        .background(
                            cardBg.copy(
                                alpha = if (liquid) {
                                    if (dark) 0.50f else 0.45f
                                } else {
                                    if (dark) 0.72f else 0.82f
                                }
                            )
                        )
                        .border(
                            // 高斯试样式（2026-12-23）：0.5dp 半透明描边
                            // 深浅自动反色，边缘更明确；液态保持 1dp 高光
                            width = if (liquid) 1.dp else 0.5.dp,
                            color = if (liquid) {
                                Color.White.copy(alpha = if (dark) 0.16f else 0.65f)
                            } else if (dark) {
                                Color.White.copy(alpha = 0.22f)
                            } else {
                                Color.Black.copy(alpha = 0.14f)
                            },
                            shape = CircleShape,
                        )
                } else if (liquid) {
                    Modifier.drawBackdrop(
                        backdrop = liquidBackdrop,
                        shape = { CircleShape },
                        effects = {
                            vibrancy()
                            // 液态轻模糊（非高斯重磨砂）：尽量透+一点玻璃感
                            blur(with(density) { 5.dp.toPx() })
                            lens(
                                refractionHeight = with(density) { 20.dp.toPx() },
                                refractionAmount = with(density) { 42.dp.toPx() },
                                depthEffect = true,
                                chromaticAberration = true,
                            )
                        },
                        onDrawSurface = { drawRect(liquidTint) },
                    )
                } else {
                    // 高斯试样式（2026-12-23 用户定）：边缘不明确，
                    // 加 0.5dp 半透明描边深浅自动反色 + 轻柔阴影；
                    // 只动高斯悬浮底栏，液态/贴底不动
                    Modifier
                        .shadow(
                            elevation = 24.dp,
                            shape = CircleShape,
                            ambientColor = Color.Black.copy(alpha = 0.16f),
                            spotColor = Color.Black.copy(alpha = 0.16f),
                        )
                        .clip(CircleShape)
                        .hazeBlur(
                            input = HazeInput.Sources(hazeState),
                            style = blurStyle,
                        )
                        .border(
                            width = 0.5.dp,
                            color = if (dark) {
                                Color.White.copy(alpha = 0.22f)
                            } else {
                                Color.Black.copy(alpha = 0.14f)
                            },
                            shape = CircleShape,
                        )
                },
            ),
    ) {
        if (underlayAlpha > 0.01f) {
            Box(
                modifier = Modifier.fillMaxSize()
                    .padding(1.dp)
                    .clip(CircleShape)
                    .background(
                        cardBg.copy(
                            alpha = (if (liquid) {
                                if (dark) 0.50f else 0.45f
                            } else {
                                if (dark) 0.72f else 0.82f
                            }) * underlayAlpha,
                        ),
                    ),
            )
        }
        Box(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        // 多选借用胶囊：内容切换为多选功能栏，退出恢复三标签（淡入 + 轻缩放）
        var lastSelection by remember { mutableStateOf<CapsuleSelection?>(null) }
        if (selection != null) lastSelection = selection
        AnimatedContent(
            targetState = selection != null,
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
            transitionSpec = {
                (fadeIn(tween(220, delayMillis = 60)) + scaleIn(tween(260, delayMillis = 60), initialScale = 0.96f))
                    .togetherWith(fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.92f))
            },
            label = "capsuleSelection",
        ) { inSelection ->
            if (inSelection) {
                lastSelection?.let { CapsuleSelectionContent(it, liquid, dark, vertical) }
            } else {
                Box {
        // 选中底胶囊（在标签行下方滑动）
        // LIQUID：primary 色块带一点透（alpha 88%）+ 高光描边；
        // BLUR（含低版本回退）：实心 primary 不变
        Box(
            modifier = Modifier
                .offset(
                    x = if (vertical) 0.dp else pillOffset,
                    y = if (vertical) pillOffset else 0.dp,
                )
                .width(if (vertical) 52.dp else tabWidth)
                .height(if (vertical) tabWidth else 52.dp)
                .then(
                    if (liquid) {
                        Modifier
                            .clip(CircleShape)
                            .background(
                                MiuixTheme.colorScheme.primary.copy(alpha = 0.88f),
                            )
                            .border(
                                width = 1.dp,
                                color = Color.White.copy(alpha = if (dark) 0.22f else 0.65f),
                                shape = CircleShape,
                            )
                    } else {
                        Modifier
                            .clip(CircleShape)
                            .background(MiuixTheme.colorScheme.primary)
                    },
                ),
        )
        if (vertical) {
            Column { CapsuleTabs(tabs, selected, vertical, hadSelection, onSelect, tabWidth) }
        } else {
            Row { CapsuleTabs(tabs, selected, vertical, hadSelection, onSelect, tabWidth) }
        }
        if (false) {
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
                        .capsuleStaggerIn(i, hadSelection)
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
            }
        }
        }
    }
}

/** 胶囊三标签（横/竖共用，竖向时宽高互换）。 */
@Composable
private fun CapsuleTabs(
    tabs: List<Pair<androidx.compose.ui.graphics.vector.ImageVector, String>>,
    selected: Int,
    vertical: Boolean,
    hadSelection: Boolean,
    onSelect: (Int) -> Unit,
    tabWidth: androidx.compose.ui.unit.Dp = 86.dp,
) {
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
                .capsuleStaggerIn(i, hadSelection)
                .width(if (vertical) 52.dp else tabWidth)
                .height(if (vertical) tabWidth else 52.dp)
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

/** 横屏经典贴边侧栏：图标+文字竖排，选中胶囊底。 */
@Composable
private fun ClassicSideRail(
    hyper: Boolean,
    selected: Int,
    onSelect: (Int) -> Unit,
    browseMode: Boolean = false,
    browseStandalone: Boolean = false,
) {
    val items = buildList {
        add(Triple(Icons.Filled.Search, MiuixIcons.Demibold.Search, "搜索"))
        if (browseMode && !browseStandalone) {
            add(Triple(Icons.AutoMirrored.Filled.List, MiuixIcons.ListView, "浏览"))
        } else {
            add(Triple(
                Icons.Filled.FavoriteBorder,
                MiuixIcons.Demibold.FavoritesFill,
                "收藏",
            ))
        }
        if (browseStandalone) {
            add(Triple(Icons.AutoMirrored.Filled.List, MiuixIcons.ListView, "浏览"))
        }
        add(Triple(Icons.Filled.Person, MiuixIcons.Demibold.Contacts, "我的"))
    }
    Row(modifier = Modifier.fillMaxHeight()) {
        Column(
            modifier = Modifier.width(84.dp).fillMaxHeight()
                .background(pageBackground())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(vertical = 16.dp),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items.forEachIndexed { i, (classicIcon, hyperIcon, label) ->
                val isSelected = i == selected
                Column(
                    modifier = Modifier.padding(vertical = 6.dp)
                        .width(64.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (isSelected) {
                                MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                            } else {
                                Color.Transparent
                            },
                        )
                        .clickable { onSelect(i) }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = if (hyper) hyperIcon else classicIcon,
                        contentDescription = label,
                        tint = if (isSelected) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.secondary
                        },
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelected) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.secondary
                        },
                    )
                }
            }
        }
        Box(
            modifier = Modifier.width(0.5.dp).fillMaxHeight()
                .background(MiuixTheme.colorScheme.secondary.copy(alpha = 0.15f)),
        )
    }
}


/**
 * 胶囊内容逐个错开弹出：每项延迟 40ms，translateY 10dp→0 + scale 0.8→1 弹簧。
 * 只动 graphicsLayer，过渡中点击不丢；进多选与回三标签共用。
 */
@Composable
private fun Modifier.capsuleStaggerIn(index: Int, enabled: Boolean = true): Modifier {
    // enabled 在挂载时定格：启动/形态切换挂载为 false 直接到位不播；
    // 多选返回三标签时新挂载为 true 才错峰。已挂载项 enabled 后变
    // true（进多选时退场中的三标签）不重播，避免退场闪一下。
    val progress = remember { Animatable(if (enabled) 0f else 1f) }
    val risePx = with(LocalDensity.current) { 10.dp.toPx() }
    LaunchedEffect(Unit) {
        if (enabled) {
            delay(index * 40L)
            progress.animateTo(
                1f,
                spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium),
            )
        }
    }
    val p = progress.value
    return this.graphicsLayer {
        alpha = p.coerceIn(0f, 1f)
        scaleX = 0.8f + 0.2f * p
        scaleY = 0.8f + 0.2f * p
        translationY = (1f - p) * risePx
    }
}

/** 多选功能栏内容：已选数量靠左 + 动作按钮均分剩余空间 + ✕ 靠右，形态沿用胶囊材质。 */
@Composable
private fun CapsuleSelectionContent(
    sel: CapsuleSelection,
    liquid: Boolean,
    dark: Boolean,
    vertical: Boolean = false,
) {
    if (vertical) {
        Column(
            modifier = Modifier.fillMaxSize().padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = sel.countText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            sel.actions.forEach { action ->
                val primary = action.kind == CapsuleActionKind.PRIMARY
                val danger = action.kind == CapsuleActionKind.DANGER
                val bg = when {
                    !action.enabled -> MiuixTheme.colorScheme.outline.copy(alpha = 0.5f)
                    danger -> Color(0xFFE5484D)
                    primary -> MiuixTheme.colorScheme.primary
                    else -> MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                }
                // 禁用态灰底时文字须 onSurface，不能配 onPrimary
                val fg = if (action.enabled && (primary || danger)) {
                    MiuixTheme.colorScheme.onPrimary
                } else {
                    MiuixTheme.colorScheme.onSurface
                }
                Box(
                    modifier = Modifier.size(44.dp).clip(CircleShape)
                        .background(bg)
                        .clickable(enabled = action.enabled) { action.onClick() },
                    contentAlignment = Alignment.Center,
                ) {
                    val icon = action.icon
                    if (icon != null) {
                        Icon(icon, action.label, tint = fg, modifier = Modifier.size(20.dp))
                    } else {
                        Text(action.label, fontSize = 12.sp, color = fg, maxLines = 1)
                    }
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            Box(
                modifier = Modifier.size(44.dp).clip(CircleShape)
                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                    .clickable { sel.onExit() },
                contentAlignment = Alignment.Center,
            ) {
                Text("✕", fontSize = 16.sp, color = MiuixTheme.colorScheme.onSurface)
            }
        }
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth().height(52.dp)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // 已选数变化时轻微跳动（scale 脉冲），首次出现不跳
        val countPulse = remember { Animatable(1f) }
        var lastCountText by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(sel.countText) {
            if (lastCountText != null && lastCountText != sel.countText) {
                countPulse.snapTo(1.18f)
                countPulse.animateTo(
                    1f,
                    spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
                )
            }
            lastCountText = sel.countText
        }
        Text(
            text = sel.countText,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier
                .capsuleStaggerIn(0)
                .graphicsLayer {
                    scaleX = countPulse.value
                    scaleY = countPulse.value
                },
        )
        // 功能多（>=4）放不下时只用图标、不加文字；<=3 保持图标+文字
        val iconOnly = sel.actions.size >= 4
        sel.actions.forEachIndexed { actionIndex, action ->
            val primary = action.kind == CapsuleActionKind.PRIMARY
            val danger = action.kind == CapsuleActionKind.DANGER
            val bg = when {
                !action.enabled -> MiuixTheme.colorScheme.outline.copy(alpha = 0.5f)
                danger -> Color(0xFFE5484D).copy(alpha = if (liquid) 0.88f else 1f)
                primary -> MiuixTheme.colorScheme.primary.copy(alpha = if (liquid) 0.88f else 1f)
                else -> MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f)
            }
            // 禁用态灰底时文字须 onSurface，不能配 onPrimary
            val fg = if (action.enabled && (primary || danger)) {
                MiuixTheme.colorScheme.onPrimary
            } else {
                MiuixTheme.colorScheme.onSurface
            }
            Row(
                modifier = Modifier.weight(1f).capsuleStaggerIn(actionIndex + 1).height(44.dp)
                    .clip(CircleShape)
                    .background(bg)
                    .clickable(enabled = action.enabled) { action.onClick() }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                action.icon?.let {
                    Icon(
                        imageVector = it,
                        contentDescription = action.label,
                        tint = fg,
                        modifier = Modifier.size(if (iconOnly) 20.dp else 17.dp),
                    )
                    if (!iconOnly) Spacer(modifier = Modifier.width(5.dp))
                }
                if (!iconOnly) {
                    Text(
                        text = action.label,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = fg,
                        maxLines = 1,
                    )
                }
            }
        }
        // 退出多选
        Box(
            modifier = Modifier.capsuleStaggerIn(sel.actions.size + 1).size(44.dp)
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                .clickable { sel.onExit() },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "✕",
                fontSize = 16.sp,
                color = MiuixTheme.colorScheme.onSurface,
            )
        }
    }
}

