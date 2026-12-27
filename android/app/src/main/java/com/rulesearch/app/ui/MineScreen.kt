package com.rulesearch.app.ui

import android.content.ContentValues
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.core.graphics.drawable.toBitmap
import com.rulesearch.app.AccentColor
import com.rulesearch.app.AppFont
import com.rulesearch.app.SearchViewModel
import com.rulesearch.app.ThemeMode
import com.rulesearch.app.UpdateSourceMode
import com.rulesearch.app.UiStyle
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import com.rulesearch.app.BuildConfig
import com.rulesearch.app.R
import com.rulesearch.app.ui.components.PredictiveBackPage
import com.rulesearch.app.ui.components.rememberScreenCornerRadius
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Blocklist
import top.yukonga.miuix.kmp.icon.extended.ChevronBackward
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.ExpandMore
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.extended.Favorites
import top.yukonga.miuix.kmp.icon.extended.Hide
import top.yukonga.miuix.kmp.icon.extended.Image
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.Layers
import top.yukonga.miuix.kmp.icon.extended.ListView
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.extended.Show
import top.yukonga.miuix.kmp.icon.extended.Sidebar
import top.yukonga.miuix.kmp.icon.extended.Store
import top.yukonga.miuix.kmp.icon.extended.Theme
import top.yukonga.miuix.kmp.icon.extended.Timer
import top.yukonga.miuix.kmp.icon.extended.Tune
import top.yukonga.miuix.kmp.icon.extended.Update
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** "我的"页（底部 dock 的"我的"标签）：足迹 / 搜索源 / 内容过滤 / 关于，二级页面结构。 */
@Composable
fun MineTab(
    vm: SearchViewModel,
    bottomInset: Dp = 0.dp,
    onSecondaryChange: (Boolean) -> Unit = {},
    // 一级 Pager 锁：只认二级页是否真实打开，进页上锁、回菜单解锁；
    // 与 onSecondaryChange 分开，后者在退出动画开始就提前放底栏出来
    onPagerLockChange: (Boolean) -> Unit = {},
    // 二级页进/退/手势过渡中：上层冻结底栏玻璃采样，防采样层
    // 随整页滑动每帧重录、胶囊闪烁（返回闪烁根因之一）
    onTransitionChange: (Boolean) -> Unit = {},
) {
    var page by remember { mutableStateOf<String?>(null) } // null=菜单
    var selectedLicense by remember { mutableStateOf<LicenseEntry?>(null) }
    // Menu scroll hoisted: secondary page moves Menu to underlayer slot,
    // disposing its own rememberScrollState and losing position on return.
    val menuScrollState = rememberScrollState()
    // 箭头返回退出动画进行中：挡重复点击与手势返回，防连跳两级
    var exiting by remember { mutableStateOf(false) }
    // 底栏显隐同步通知：LaunchedEffect 事后通知会晚一帧，
    // 底栏与页面动画错位闪烁；改在 openPage/doBack/goBack 同步调用
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { onSecondaryChange(false); onPagerLockChange(false); onTransitionChange(false) }
    }

    // 二级页进场进度。前进导航必须在切 page 前同步置 0：靠
    // LaunchedEffect(page) 事后置 0 时首帧 enter 还是旧值 1，
    // 下一级整页先闪现一帧再滑入（2026-12-19 用户实证）。
    var enter by remember { mutableFloatStateOf(1f) }
    // 许可详情进场进度同样上提保活：箭头返回要动画 detailEnter 滑出，
    // 放在 key 块内 remember 时上层拿不到、只能瞬间跳变闪烁
    var detailEnter by remember { mutableFloatStateOf(0f) }
    // 预测性返回进度：下层变暗随手势消退。声明提前到 doBack 之前，
    // 返回切页同一帧清零，不等退出容器先清零弹回一帧
    var backProgress by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    // 进场动画任务：返回/再前进时先取消，防与退出动画同写 enter
    // 互相抢帧闪烁（进场修复后返回仍闪的竞态之一）
    var enterJob by remember { mutableStateOf<Job?>(null) }
    var detailEnterJob by remember { mutableStateOf<Job?>(null) }
    val openPage: (String) -> Unit = { target ->
        enterJob?.cancel()
        onTransitionChange(true)
        enter = 0f
        page = target
        onSecondaryChange(true)
        onPagerLockChange(true)
    }

    // 首页零规则提示请求打开规则商店：直接进商店子页
    LaunchedEffect(vm.openStoreRequest) {
        if (vm.openStoreRequest > 0) {
            selectedLicense = null
            openPage("store")
            // 消费掉这次请求：不然下次进“我的”页 effect 重跑又跳商店
            vm.consumeOpenStoreRequest()
        }
    }

    // 层级返回：详情 -> 许可列表 -> 关于 -> 我的菜单；商店是我的二级页，直接回菜单
    // 返回上一级时抑制目标页进场滑入：否则当前页滑出后目标页又从右滑入，
    // 连续两段动画（许可详情->许可列表、许可列表->关于，2026-12-15 用户实证）
    var returning by remember { mutableStateOf(false) }
    // 防连跳：退出动画 420ms 期间二次返回（连滑/连点返回箭头，箭头位置
    // 与上一级重合）会把刚回到的关于页又弹掉、直达菜单（2026-12-19
    // 用户实证概率触发）。但一刀切 550ms 锁会吞掉快速连滑的合法第二
    // 次返回、卡在许可页退不出（同日用户实证）。改为按来源判别：
    // 箭头点击保留 550ms 锁；手势看起始时刻——在上次返回执行之后
    // 才开始的手势是合法连滑，放行；退出动画期间就已开始（与上次
    // 返回重叠）的手势才挡。锁在 MineTab 层保活，不随 key(page) 清零。
    var lastBackAt by remember { mutableStateOf(0L) }
    val doBack: () -> Unit = {
        lastBackAt = android.os.SystemClock.uptimeMillis()
        returning = true
        // 切页同一帧清手势进度、目标页直接到位：退出容器不再先清零
        // 弹回一帧，目标页也不靠 LaunchedEffect 事后置 enter=1 闪现
        backProgress = 0f
        enter = 1f
        onTransitionChange(false)
        when {
            selectedLicense != null -> selectedLicense = null
            page == "license" -> page = "about"
            else -> page = null
        }
        onSecondaryChange(page != null || selectedLicense != null)
        onPagerLockChange(page != null || selectedLicense != null)
    }
    // 箭头返回补退出动画：此前点箭头直接切页，二级页瞬间消失、
    // 下层模糊暗罩瞬间变清晰菜单，返回闪烁（2026-12-19 用户实证）。
    // 复用进场进度反向动画：整页向右滑出，下层模糊/暗罩随 enter 消退
    val goBack: () -> Unit = {
        if (!exiting &&
            android.os.SystemClock.uptimeMillis() - lastBackAt >= 550L
        ) {
            exiting = true
            enterJob?.cancel()
            detailEnterJob?.cancel()
            onTransitionChange(true)
            if (selectedLicense == null && page != "license") onSecondaryChange(false)
            val fromDetail = selectedLicense != null
            scope.launch {
                if (fromDetail) {
                    animate(detailEnter, 0f, animationSpec = SecondaryEnterSpec) { v, _ ->
                        detailEnter = v
                    }
                } else {
                    animate(enter, 0f, animationSpec = SecondaryEnterSpec) { v, _ ->
                        enter = v
                    }
                }
                exiting = false
                doBack()
            }
        }
    }
    // 手势进度统一处理：与箭头路对齐——回菜单时底栏在退出动画
    // 开始就同步滑入，而不是退出结束切页时才突然出现闪一下
    // （2026-12-19 用户实证箭头不闪、手势闪，两路差异在此）。
    // 预测开时预览期底栏同步露出，取消（进度回 0）再恢复隐藏。
    val onGestureProgress: (Float) -> Unit = { v ->
        backProgress = v
        if (v > 0f) {
            onTransitionChange(true)
            if (selectedLicense == null && page != "license") {
                onSecondaryChange(false)
            }
        } else {
            onSecondaryChange(page != null || selectedLicense != null)
            if (!exiting) onTransitionChange(false)
        }
    }
    val goBackGesture: (Long) -> Boolean = { gestureStart ->
        when {
            // 箭头退出动画中手势返回已被消费，算已执行防容器弹回
            exiting -> true
            gestureStart >= lastBackAt -> {
                doBack()
                true
            }
            else -> false
        }
    }

    @Composable
    fun Menu() {
        // 一级菜单垫状态栏 + 贴底栏高度（原 AppRoot 的 insets padding 下放至此），
        // 二级页不走这里、整页盖满含状态栏区
        Box(
            modifier = Modifier.fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = bottomInset),
        ) {
        MineMenu(
            vm = vm,
            scrollState = menuScrollState,
            onFootprints = { openPage("footprints") },
            onRules = { openPage("rules") },
            onStore = { openPage("store") },
            onBlocklist = { openPage("blocklist") },
            onAppearance = { openPage("appearance") },
            onHome = { openPage("home") },
            onBackup = { openPage("backup") },
            onSponsor = { openPage("sponsor") },
            onAbout = { openPage("about") },
            onUpdate = { openPage("update") },
        )
        }
    }

    // 预测性返回预览时下层页面只作背景：吞掉触摸，防手势中误触下层按钮
    @Composable
    fun BlockTouches() {
        Box(
            modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent().changes.forEach { it.consume() }
                    }
                }
            },
        )
    }

    // 二级页 edge-to-edge：容器上延到状态栏下，整页含状态栏区背景一起滑，
    // 系统图标不动（2026-12-15 用户要求）；内容再垫回状态栏高度。
    // 真实状态栏高度：Compose insets 与 rootWindowInsets 取大者。
    // 实测只读 Compose insets 时内容层 padding 不足、标题顶进通知栏
    // （2026-12-15 染色截图），rootWindowInsets 是系统上报的真实高度。
    val rootView = androidx.compose.ui.platform.LocalView.current
    val statusTop = with(LocalDensity.current) {
        val composeTop = WindowInsets.statusBars.getTop(this)
        val rootTop = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            rootView.rootWindowInsets
                ?.getInsets(android.view.WindowInsets.Type.statusBars())?.top ?: 0
        } else {
            @Suppress("DEPRECATION") rootView.rootWindowInsets?.systemWindowInsetTop ?: 0
        }
        maxOf(composeTop, rootTop).toDp()
    }
    // 滑入页左缘圆角匹配屏幕物理圆角
    val screenCorner = rememberScreenCornerRadius()

    // 二级页进场轻滑淡入。enter 上提到许可详情 early-return 之前保活：
    // 详情打开时二级分支被卸载，返回时若 enter 重建为 0，许可列表会再滑入一次。
    // returning 时目标页直接到位不播进场，只保留当前页的退出动画一段。
    LaunchedEffect(page) {
        if (page != null) {
            if (returning) {
                enter = 1f
                returning = false
                onTransitionChange(false)
            } else {
                enterJob?.cancel()
                enterJob = scope.launch {
                    animate(0f, 1f, animationSpec = SecondaryEnterSpec) { value, _ -> enter = value }
                    if (!exiting && backProgress == 0f) onTransitionChange(false)
                }
            }
        } else {
            returning = false
        }
    }
    // 许可详情返回后清 returning（page 未变、上面 effect 不重跑，enter 本就保活为 1）
    LaunchedEffect(selectedLicense) {
        if (selectedLicense == null && page == "license") returning = false
    }

    // 许可详情页单独渲染（MineSubPage 提供返回），下层垫许可列表供预测性返回预览
    if (selectedLicense != null) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 下层像真被盖住：整层阴影暗罩 + 模糊。开/关预测返回都提前消失（35% 前退完、不残留）
            val previewT = (if (vm.predictiveBack) backProgress / 0.35f else backProgress)
                .coerceIn(0f, 1f)
            val preview = previewT * previewT * (3f - 2f * previewT)
            // 下层同样垫状态栏高度：不垫时下层返回箭头顶进通知栏，
            // 滑入/手势预览时可见（2026-12-15 用户实证，关于->许可同理）
            Box(modifier = Modifier.fillMaxSize().padding(top = statusTop).blur(
                radius = (14f * detailEnter * (1f - preview)).dp,
                edgeTreatment = BlurredEdgeTreatment.Unbounded,
            )) {
                SecondaryPageBackground(vm)
                MineSubPage(onBack = {}) { LicensePage(onEntryClick = {}) }
            }
            Box(modifier = Modifier.fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f * detailEnter * (1f - preview))))
            BlockTouches()
            if (exiting) BlockTouches()
            key("licenseDetail") {
                LaunchedEffect(Unit) {
                    detailEnterJob?.cancel()
                    detailEnterJob = scope.launch {
                        animate(0f, 1f, animationSpec = SecondaryEnterSpec) { value, _ -> detailEnter = value }
                        if (!exiting && backProgress == 0f) onTransitionChange(false)
                    }
                }
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                Box(
                    // 容器真全屏：Pager 已全屏含状态栏区，背景 fillMaxSize
                    // 即盖满上下；容器再过冲会与内容补偿叠加错位、标题顶进
                    // 通知栏（2026-12-15 染色实测少垫约 96dp），故不再过冲
                    modifier = Modifier.fillMaxSize()
                        .graphicsLayer {
                            translationX = (1f - detailEnter) * size.width
                            // 左缘投影：滑入时在下层上投下影子
                            shadowElevation = 36f * (1f - detailEnter)
                            shape = RoundedCornerShape(topStart = screenCorner, bottomStart = screenCorner)
                            clip = true
                        },
                ) {
                    PredictiveBackPage(
                        predictive = vm.predictiveBack,
                        onBack = goBackGesture,
                        onProgress = onGestureProgress,
                    ) {
                        SecondaryPageBackground(vm)
                        // 内容只垫真实状态栏高度，返回键/标题落在图标下方
                        Box(modifier = Modifier.fillMaxSize()
                            .padding(top = statusTop)
                            .graphicsLayer { alpha = if (exiting) 1f else (detailEnter * 1.5f).coerceAtMost(1f) }) {
                            MineSubPage(onBack = goBack) {
                                LicenseDetailPage(entry = selectedLicense!!)
                            }
                        }
                    }
                }
                }
            }
        }
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 菜单恒定单份组合垫底：license 时也不卸载，返回不再换槽
        // 重挂载闪烁；无二级页时不挂 blur 层，免半径 0 仍建渲染层
        if (page == null) {
            Menu()
        } else {
            // 预测关时模糊随退出进度同步消退（同箭头 enter 路）：
            // 原 35% 前退完，页面才移出一点下层就突然变清晰闪一下
            val gestureT = (if (vm.predictiveBack) backProgress / 0.35f else backProgress)
                .coerceIn(0f, 1f)
            Box(modifier = Modifier.fillMaxSize().blur(
                radius = (14f * enter * (1f - gestureT.let { it * it * (3f - 2f * it) })).dp,
                edgeTreatment = BlurredEdgeTreatment.Unbounded,
            )) { Menu() }
        }
        // 下层预览页：license 的上层是关于，其余二级页上层是我的菜单
        if (page != null) {
            // 下层像真被盖住：整层阴影暗罩 + 模糊，随滑入加深。
            // 开/关预测返回都提前消失（35% 前退完、不残留）。静止全盖免模糊省性能
            val previewT = (if (vm.predictiveBack) backProgress / 0.35f else backProgress)
                .coerceIn(0f, 1f)
            val preview = previewT * previewT * (3f - 2f * previewT)
            // 模糊半径连续变化：原 enter<0.999 阈值在退出起步瞬间
            // 模糊 0->14dp 跳变，下层边缘闪一下（返回闪烁根因之一）
            val underBlur = (14f * enter * (1f - preview)).dp
            if (page == "license") {
                Box(modifier = Modifier.fillMaxSize().blur(
                    radius = underBlur,
                    edgeTreatment = BlurredEdgeTreatment.Unbounded,
                )) {
                    // 下层关于页垫状态栏：否则其返回箭头顶进通知栏
                    Box(modifier = Modifier.fillMaxSize().padding(top = statusTop)) {
                        // 关于页内容透明区须垫不透明背景，否则底部露出菜单外观行串页
                        SecondaryPageBackground(vm)
                        MineSubPage(onBack = {}) { AboutPage(vm = vm, onLicense = {}) }
                    }
                }
            }
            Box(modifier = Modifier.fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f * enter * (1f - preview))))
            BlockTouches()
            if (exiting) BlockTouches()
        }
        if (page != null) {
            key(page) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                Box(
                    // 容器真全屏：Pager 已全屏含状态栏区，背景 fillMaxSize
                    // 即盖满上下；容器再过冲会与内容补偿叠加错位、标题顶进
                    // 通知栏（2026-12-15 染色实测少垫约 96dp），故不再过冲
                    modifier = Modifier.fillMaxSize()
                        .graphicsLayer {
                            // 整页不做 alpha 淡入：透明会露出下层一级菜单；淡入只加在内容层
                            translationX = (1f - enter) * size.width
                            // 左缘投影：整屏滑入时影子扫过一级页，更立体
                            shadowElevation = 36f * (1f - enter)
                            shape = RoundedCornerShape(topStart = screenCorner, bottomStart = screenCorner)
                            clip = true
                        },
                ) {
                    PredictiveBackPage(onBack = goBackGesture, predictive = vm.predictiveBack, onProgress = onGestureProgress) {
                        SecondaryPageBackground(vm)
                        // 内容层淡入：背景已不透明盖住一级，淡入只作用内容，
                        // 滑入不顿挫、也不会透出一级菜单（2026-12-15 用户要求）
                        Box(modifier = Modifier.fillMaxSize()
                            .padding(top = statusTop)
                            .graphicsLayer { alpha = if (exiting) 1f else (enter * 1.5f).coerceAtMost(1f) }) {
                        when (page) {
                                "footprints" -> MineSubPage(onBack = goBack) { FootprintsTab(vm = vm) }
                                "rules" -> MineSubPage(onBack = goBack) { ManageTab(vm = vm, onOpenStore = { openPage("store") }) }
                                "store" -> MineSubPage(onBack = goBack) { RuleStoreScreen(vm = vm) }
                                "blocklist" -> MineSubPage(onBack = goBack) { BlocklistPage(vm = vm) }
                                "appearance" -> MineSubPage(onBack = goBack) { AppearancePage(vm = vm) }
                                "home" -> MineSubPage(onBack = goBack) { HomeSettingsPage(vm = vm) }
                                "backup" -> MineSubPage(onBack = goBack) { BackupPage(vm = vm) }
                                "sponsor" -> MineSubPage(onBack = goBack) { SponsorPage() }
                                "about" -> MineSubPage(onBack = goBack) { AboutPage(vm = vm, onLicense = { openPage("license") }) }
                                "update" -> MineSubPage(onBack = goBack) { UpdatePage(vm = vm) }
                                "license" -> MineSubPage(onBack = goBack) {
                                    LicensePage(onEntryClick = { detailEnterJob?.cancel(); onTransitionChange(true); detailEnter = 0f; selectedLicense = it })
                                }
                            else -> Menu()
                        }
                        }
                    }
                }
                }
            }
        }
    }
}


// 二级页进场：380ms 强调减速曲线、整屏宽滑入。原 220ms + 屏宽 6% 位移太快太短、
// 像顿一下就到位（2026-12-15 用户对比 mock 滑入后要求放宽）。
private val SecondaryEnterSpec =
    tween<Float>(durationMillis = 380, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))

/**
 * 二级页不透明背景：预测性返回把一级菜单垫在下层预览，
 * 二级页本身透明会与下层叠显（2026-12-15 用户实证）。
 * 复刻全局背景（主题底色 + 背景图 + 遮罩，裁切位置与 AppRoot 一致），
 * 平时完全盖住一级，手势缩放时才从边缘露出下层。
 */
@Composable
private fun SecondaryPageBackground(vm: SearchViewModel) {
    // 容器已 edge-to-edge 延展到状态栏下，本层起点即屏顶；
    // 与 AppRoot 全局背景同裁切（上下各延展 96dp），位置对齐不跳动，
    // 状态栏区背景随整页一起滑入/手势缩放。
    // 背景图与全局同尺寸同位置（上下延展 96dp），裁切对齐不跳动；
    // 延展部分被屏边裁掉，状态栏区与底部由 fillMaxSize 底色盖满
    val extend = Modifier.fillMaxWidth()
        .requiredHeight(LocalConfiguration.current.screenHeightDp.dp + 192.dp)
        .offset(y = (-96).dp)
    Box(modifier = Modifier.fillMaxSize().background(pageBackground())) {
        vm.backgroundImage?.let { path ->
            // 共用全局背景已解码位图：进场首帧不再主线程解码整图
            val bmp = remember(path, vm.backgroundVersion) {
                BackgroundBitmapCache.get(path, vm.backgroundVersion)
            }
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = extend,
                )
                Box(
                    modifier = extend.background(
                        pageBackground().copy(alpha = vm.backgroundMask)
                    )
                )
            }
        }
    }
}

/** "我的"一级菜单：页底浅灰 + 四组白卡片（mock 样式）。 */
@Composable
private fun MineMenu(
    vm: SearchViewModel,
    scrollState: ScrollState,
    onFootprints: () -> Unit,
    onRules: () -> Unit,
    onStore: () -> Unit,
    onBlocklist: () -> Unit,
    onAppearance: () -> Unit,
    onHome: () -> Unit,
    onBackup: () -> Unit,
    onSponsor: () -> Unit,
    onAbout: () -> Unit,
    onUpdate: () -> Unit,
) {
    if (LocalUiStyle.current == UiStyle.HYPER) {
        MineMenuHyper(vm, scrollState, onFootprints, onRules, onStore, onBlocklist, onAppearance, onHome, onBackup, onSponsor, onAbout, onUpdate)
        return
    }
    val health = vm.ruleHealth
    val healthSub = if (health.isNotEmpty()) {
        " · ${health.count { it.value.ok }}/${health.size} 正常"
    } else {
        ""
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(scrollState),
    ) {
        ChristmasTitle(
            text = "我的",
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 24.dp, end = 20.dp, top = if (LocalLandscape.current) 24.dp else 64.dp, bottom = 16.dp),
        )
        val cards = listOf<@Composable () -> Unit>(
            {
            // 1. 足迹
            MineCard(onClick = onFootprints) {
                MineMenuRow(
                    title = "足迹",
                    trailing = {
                        Box(
                            modifier = Modifier.clip(CircleShape)
                                .background(Color(0xFFC7C7CC))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = "${vm.footprints.size}",
                                fontSize = 12.sp,
                                color = Color.White,
                            )
                        }
                    },
                )
            }
            },
            {
            // 2. 规则管理 + 规则商店 + 内容过滤（一张卡片三行）
            MineCard(onClick = null) {
                MineMenuRow(
                    title = "规则管理",
                    trailing = {
                        Text(
                            text = "${vm.rules.size} 条规则$healthSub",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.secondary,
                        )
                    },
                    onClick = onRules,
                )
                Box(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp)
                        .height(0.5.dp).background(MiuixTheme.colorScheme.outline),
                )
                MineMenuRow(
                    title = "规则商店",
                    trailing = {
                        Text(
                            text = "从清单挑规则安装",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.secondary,
                        )
                    },
                    onClick = onStore,
                )
                Box(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp)
                        .height(0.5.dp).background(MiuixTheme.colorScheme.outline),
                )
                MineMenuRow(
                    title = "内容过滤",
                    trailing = {
                        Text(
                            text = "${vm.blockedWords.size} 个词",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.secondary,
                        )
                    },
                    onClick = onBlocklist,
                )
            }
            },
            {
            // 3. 外观
            MineCard(onClick = onAppearance) {
                MineMenuRow(
                    title = "外观",
                    trailing = {
                        Text(
                            text = "${vm.uiStyle.label} · ${vm.themeMode.label}",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.secondary,
                        )
                    },
                )
            }
            },
            {
            // 主页入口（2026-12-27 用户定：合并成一级菜单入口放外观下方，
            // 二级页含历史搜索/浏览页独立显示/预测性返回）
            MineCard(onClick = onHome) {
                MineMenuRow(title = "主页", trailing = null)
            }
            },
            {
            MineCard(onClick = onBackup) {
                MineMenuRow(
                    title = "备份",
                    trailing = {
                        Text(
                            text = "导出 / 导入恢复",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.secondary,
                        )
                    },
                )
            }
            },
            {
            // 4. 赞助支持
            MineCard(onClick = onSponsor) {
                MineMenuRow(
                    title = "赞助支持",
                    trailing = {
                        Text(
                            text = "请作者喝杯咖啡",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.secondary,
                        )
                    },
                )
            }
            },
            {
            // 5. 检查更新
            MineCard(onClick = onUpdate) {
                MineMenuRow(
                    title = "检查更新",
                    trailing = {
                        if (vm.hasNewVersion) {
                            Text(
                                text = "有新版本 ${vm.knownLatest}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFE5484D),
                            )
                        } else {
                            Text(
                                text = BuildConfig.VERSION_NAME,
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.secondary,
                            )
                        }
                    },
                )
            }
            },
            {
            // 6. 关于
            MineCard(onClick = onAbout) {
                MineMenuRow(title = "关于", trailing = null)
            }
            },
        )
        if (LocalLandscape.current) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) { cards.take(3).forEach { it() } }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) { cards.drop(3).forEach { it() } }
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) { cards.forEach { it() } }
        }
    }
}

/** 白色圆角卡片容器。 */
@Composable
private fun MineCard(
    onClick: (() -> Unit)?,
    content: @Composable () -> Unit,
) {
    val mod = Modifier.fillMaxWidth()
        .clip(glassCardShape(16.dp))
        .background(cardBackground())
        .glassEdge(glassCardShape(16.dp))
    Column(
        modifier = if (onClick != null) mod.clickable(onClick = onClick) else mod,
    ) {
        content()
    }
}

@Composable
private fun MineMenuRow(
    title: String,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    // clickable 在 padding 前：涟漪/点击区铺满整行到卡边（2026-12-23）
    val mod = Modifier.fillMaxWidth().heightIn(min = 54.dp)
    Row(
        modifier = if (onClick != null) {
            mod.clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        } else {
            mod.padding(horizontal = 16.dp, vertical = 12.dp)
        },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontWeight = FontWeight.Medium,
            fontSize = 17.sp,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Box(modifier = Modifier.padding(start = 8.dp)) { trailing() }
        } else {
            Text(
                text = "〉",
                fontSize = 14.sp,
                color = MiuixTheme.colorScheme.secondary,
            )
        }
    }
}

/** 澎湃分组卡：一张卡装一组，卡内靠留白分行、无分割线。 */
@Composable
private fun HyperGroupCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .clip(glassCardShape(16.dp))
            .background(cardBackground())
            .glassEdge(glassCardShape(16.dp)),
    ) {
        content()
    }
}

/** 澎湃设置行：单色图标 24dp + 标题 + 一句说明 + 尾部（箭头/徽章/单选圈）。 */
@Composable
private fun HyperMenuRow(
    icon: ImageVector,
    title: String,
    summary: String,
    onClick: () -> Unit,
    summaryColor: Color? = null,
    trailing: @Composable () -> Unit = {
        Icon(
            imageVector = MiuixIcons.ChevronForward,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.secondary,
            modifier = Modifier.size(18.dp),
        )
    },
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.size(24.dp),
        )
        Column(modifier = Modifier.weight(1f).padding(start = 16.dp, end = 8.dp)) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            if (summary.isNotEmpty()) {
                Text(
                    text = summary,
                    fontSize = 13.sp,
                    color = summaryColor ?: MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        trailing()
    }
}

/** 澎湃单选圈：粗描边，选中黑底白点（深色反白走 primary/onPrimary）。 */
@Composable
private fun HyperRadio(selected: Boolean) {
    Box(
        modifier = Modifier.size(24.dp)
            .clip(CircleShape)
            .background(if (selected) MiuixTheme.colorScheme.primary else Color.Transparent)
            .border(
                2.5.dp,
                if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.outline,
                CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                modifier = Modifier.size(10.dp).clip(CircleShape)
                    .background(MiuixTheme.colorScheme.onPrimary),
            )
        }
    }
}

/** "我的"Miuix 菜单：自绘标题（与二级页对齐）+ SmallTitle 分组 + 图标说明行。 */
@Composable
private fun MineMenuHyper(
    vm: SearchViewModel,
    scrollState: ScrollState,
    onFootprints: () -> Unit,
    onRules: () -> Unit,
    onStore: () -> Unit,
    onBlocklist: () -> Unit,
    onAppearance: () -> Unit,
    onHome: () -> Unit,
    onBackup: () -> Unit,
    onSponsor: () -> Unit,
    onAbout: () -> Unit,
    onUpdate: () -> Unit,
) {
    val health = vm.ruleHealth
    val healthSub = if (health.isNotEmpty()) {
        " · ${health.count { it.value.ok }}/${health.size} 正常"
    } else {
        ""
    }
    Column(modifier = Modifier.fillMaxSize()) {
        ChristmasTitle(
                text = "我的",
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 24.dp, end = 20.dp, top = if (LocalLandscape.current) 24.dp else 64.dp, bottom = 16.dp),
            )
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp),
        ) {
            SmallTitle(
                text = "规则",
                insideMargin = PaddingValues(start = 4.dp, top = 8.dp, bottom = 8.dp),
            )
            HyperGroupCard {
                HyperMenuRow(
                    icon = MiuixIcons.ListView,
                    title = "规则管理",
                    summary = "${vm.rules.size} 条规则$healthSub",
                    onClick = onRules,
                )
                HyperMenuRow(
                    icon = MiuixIcons.Store,
                    title = "规则商店",
                    summary = "从清单挑规则安装",
                    onClick = onStore,
                )
            }
            SmallTitle(
                text = "其他",
                insideMargin = PaddingValues(start = 4.dp, top = 16.dp, bottom = 8.dp),
            )
            val otherRows = listOf<@Composable () -> Unit>(
                {
                HyperMenuRow(
                    icon = MiuixIcons.Timer,
                    title = "足迹",
                    summary = "最近打开的链接",
                    onClick = onFootprints,
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier.clip(CircleShape)
                                    .background(Color(0xFFC7C7CC))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = "${vm.footprints.size}",
                                    fontSize = 12.sp,
                                    color = Color.White,
                                )
                            }
                            Icon(
                                imageVector = MiuixIcons.ChevronForward,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.secondary,
                                modifier = Modifier.padding(start = 6.dp).size(18.dp),
                            )
                        }
                    },
                )
                },
                {
                HyperMenuRow(
                    icon = MiuixIcons.Blocklist,
                    title = "内容过滤",
                    summary = "结果过滤开关",
                    onClick = onBlocklist,
                )
                },
                {
                HyperMenuRow(
                    icon = MiuixIcons.Theme,
                    title = "外观",
                    summary = "${vm.uiStyle.label} · ${vm.themeMode.label}",
                    onClick = onAppearance,
                )
                },
                {
                // 主页入口放外观下方（2026-12-27 用户定）
                HyperMenuRow(
                    icon = MiuixIcons.Settings,
                    title = "主页",
                    summary = "历史搜索 / 浏览页 / 返回动画",
                    onClick = onHome,
                )
                },
                {
                HyperMenuRow(
                    icon = MiuixIcons.Layers,
                    title = "备份",
                    summary = "导出备份 / 导入恢复",
                    onClick = onBackup,
                )
                },
                {
                HyperMenuRow(
                    icon = MiuixIcons.Update,
                    title = "检查更新",
                    summary = if (vm.hasNewVersion) {
                        "有新版本 ${vm.knownLatest}"
                    } else {
                        "版本 ${BuildConfig.VERSION_NAME}"
                    },
                    onClick = onUpdate,
                    summaryColor = if (vm.hasNewVersion) Color(0xFFE5484D) else null,
                )
                },
                {
                HyperMenuRow(
                    icon = MiuixIcons.Favorites,
                    title = "赞助支持",
                    summary = "请作者喝杯咖啡",
                    onClick = onSponsor,
                )
                },
                {
                HyperMenuRow(
                    icon = MiuixIcons.Info,
                    title = "关于",
                    summary = "版本 ${BuildConfig.VERSION_NAME}",
                    onClick = onAbout,
                )
                },
            )
            if (LocalLandscape.current) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        HyperGroupCard { otherRows.take(3).forEach { it() } }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        HyperGroupCard { otherRows.drop(3).forEach { it() } }
                    }
                }
            } else {
                HyperGroupCard { otherRows.forEach { it() } }
            }
            Spacer(modifier = Modifier.height(24.dp + LocalFloatingBarInset.current))
        }
    }
}

/** "我的"二级页面：顶部返回行 + 内容。 */
@Composable
private fun MineSubPage(onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, start = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MiuixIcons.Demibold.ChevronBackward,
                    contentDescription = "返回",
                    tint = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Box(modifier = Modifier.fillMaxSize().weight(1f).padding(top = 12.dp)) {
            content()
        }
    }
}

/**
 * 主页二级页（2026-12-27 用户定）：一级菜单入口在外观下方，
 * 页内含历史搜索、浏览页独立显示、预测性返回三项开关。
 */
@Composable
private fun HomeSettingsPage(vm: SearchViewModel) {
    if (LocalUiStyle.current == UiStyle.HYPER) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = "主页",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 32.sp,
                modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 16.dp),
            )
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
            ) {
                HyperGroupCard {
                    HyperMenuRow(
                        icon = MiuixIcons.Timer,
                        title = "历史搜索",
                        summary = "在主页显示历史搜索，搜索页不受影响",
                        onClick = { vm.updateHomeHistoryVisible(!vm.homeHistoryVisible) },
                        trailing = {
                            Switch(
                                checked = vm.homeHistoryVisible,
                                onCheckedChange = { vm.updateHomeHistoryVisible(it) },
                            )
                        },
                    )
                    HyperMenuRow(
                        icon = MiuixIcons.ListView,
                        title = "浏览页独立显示",
                        summary = "开启后底栏单独显示浏览，关闭后在收藏页切换",
                        onClick = { vm.updateBrowseStandalone(!vm.browseStandalone) },
                        trailing = {
                            Switch(
                                checked = vm.browseStandalone,
                                onCheckedChange = { vm.updateBrowseStandalone(it) },
                            )
                        },
                    )
                    HyperMenuRow(
                        icon = MiuixIcons.Layers,
                        title = "预测性返回",
                        summary = "返回时缩放预览下层，关掉直接横移退出",
                        onClick = { vm.updatePredictiveBack(!vm.predictiveBack) },
                        trailing = {
                            Switch(
                                checked = vm.predictiveBack,
                                onCheckedChange = { vm.updatePredictiveBack(it) },
                            )
                        },
                    )
                }
                Spacer(modifier = Modifier.height(24.dp + LocalFloatingBarInset.current))
            }
        }
        return
    }
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(
            text = "主页",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 32.sp,
            modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 16.dp),
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .clip(glassCardShape(16.dp))
                .background(cardBackground())
                .glassEdge(glassCardShape(16.dp)),
        ) {
            MineMenuRow(
                title = "历史搜索",
                trailing = {
                    Switch(
                        checked = vm.homeHistoryVisible,
                        onCheckedChange = { vm.updateHomeHistoryVisible(it) },
                    )
                },
                onClick = { vm.updateHomeHistoryVisible(!vm.homeHistoryVisible) },
            )
            Box(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp)
                    .height(0.5.dp).background(MiuixTheme.colorScheme.outline),
            )
            MineMenuRow(
                title = "浏览页独立显示",
                trailing = {
                    Switch(
                        checked = vm.browseStandalone,
                        onCheckedChange = { vm.updateBrowseStandalone(it) },
                    )
                },
                onClick = { vm.updateBrowseStandalone(!vm.browseStandalone) },
            )
            Box(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp)
                    .height(0.5.dp).background(MiuixTheme.colorScheme.outline),
            )
            MineMenuRow(
                title = "预测性返回",
                trailing = {
                    Switch(
                        checked = vm.predictiveBack,
                        onCheckedChange = { vm.updatePredictiveBack(it) },
                    )
                },
                onClick = { vm.updatePredictiveBack(!vm.predictiveBack) },
            )
        }
        Spacer(modifier = Modifier.height(24.dp + LocalFloatingBarInset.current))
    }
}

/** 外观页：样式（经典/澎湃）+ 亮度（跟随系统/浅色/深色），当前项打勾，切换立即生效。 */
@Composable
private fun AppearancePage(vm: SearchViewModel) {
    if (LocalUiStyle.current == UiStyle.HYPER) {
        AppearanceHyper(vm)
        return
    }
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(
            text = "外观",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 32.sp,
            modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 16.dp),
        )
        val appearanceBlocks = listOf<@Composable () -> Unit>(
{
        // 样式组
        Text(
            text = "界面样式",
            fontWeight = FontWeight.Medium,
            fontSize = 17.sp,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 32.dp, bottom = 8.dp),
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .clip(glassCardShape(16.dp))
                .background(cardBackground())
                .glassEdge(glassCardShape(16.dp)),
        ) {
            UiStyle.entries.forEachIndexed { i, style ->
                if (i > 0) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp)
                            .height(0.5.dp).background(MiuixTheme.colorScheme.outline),
                    )
                }
                MineMenuRow(
                    title = style.label,
                    trailing = {
                        if (vm.uiStyle == style) {
                            Text(
                                text = "✓",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                    },
                    onClick = { vm.setStyle(style) },
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
},
{
        // 深浅模式：一行 + 锚定下拉
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .clip(glassCardShape(16.dp))
                .background(cardBackground())
                .glassEdge(glassCardShape(16.dp)),
        ) {
            ThemeModeDropdown(vm)
        }
        Spacer(modifier = Modifier.height(16.dp))
},
{
        // 高亮色组
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .clip(glassCardShape(16.dp))
                .background(cardBackground())
                .glassEdge(glassCardShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Text(
                text = "高亮色",
                fontWeight = FontWeight.Medium,
                fontSize = 17.sp,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(12.dp))
            AccentColorRow(vm)
        }
        Spacer(modifier = Modifier.height(16.dp))
},
{
        // 字体组：MiSans（默认）/ 系统字体，两种样式都生效
        Text(
            text = "字体",
            fontWeight = FontWeight.Medium,
            fontSize = 17.sp,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 32.dp, bottom = 8.dp),
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .clip(glassCardShape(16.dp))
                .background(cardBackground())
                .glassEdge(glassCardShape(16.dp)),
        ) {
            AppFont.entries.forEachIndexed { i, font ->
                if (i > 0) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp)
                            .height(0.5.dp).background(MiuixTheme.colorScheme.outline),
                    )
                }
                MineMenuRow(
                    title = font.label,
                    trailing = {
                        if (vm.appFont == font) {
                            Text(
                                text = "✓",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                    },
                    onClick = { vm.setFont(font) },
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
},
{
        Text(
            text = "背景",
            fontWeight = FontWeight.Medium,
            fontSize = 17.sp,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 32.dp, bottom = 8.dp),
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .clip(glassCardShape(16.dp))
                .background(cardBackground())
                .glassEdge(glassCardShape(16.dp)),
        ) {
            BackgroundImageGroup(vm)
        }
        Spacer(modifier = Modifier.height(16.dp))
},
{
        Text(
            text = "应用图标",
            fontWeight = FontWeight.Medium,
            fontSize = 17.sp,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 32.dp, bottom = 8.dp),
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .clip(glassCardShape(16.dp))
                .background(cardBackground())
                .glassEdge(glassCardShape(16.dp))
                .padding(16.dp),
        ) {
            AppIconGroup()
        }
        Spacer(modifier = Modifier.height(16.dp))
},
        )
        if (LocalLandscape.current) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(0.dp), verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) { appearanceBlocks.take(4).forEach { it() } }
                Column(modifier = Modifier.weight(1f)) { appearanceBlocks.drop(4).forEach { it() } }
            }
        } else {
            appearanceBlocks.forEach { it() }
        }
        Spacer(modifier = Modifier.height(24.dp + LocalFloatingBarInset.current))
    }
}

/**
 * 深浅模式下拉：Miuix 原生 WindowDropdownPreference（HyperCopy 同款形态：
 * 右侧当前值 + 上下箭头、锚定圆角菜单、选中项高亮底 + 对勾指示）。
 * 经典与 Miuix 共用，点选即生效、点外面收起。
 */
@Composable
private fun ThemeModeDropdown(vm: SearchViewModel) {
    top.yukonga.miuix.kmp.preference.WindowDropdownPreference(
        title = "深浅模式",
        items = ThemeMode.entries.map { it.label },
        selectedIndex = ThemeMode.entries.indexOf(vm.themeMode),
        onSelectedIndexChange = { vm.setTheme(ThemeMode.entries[it]) },
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
    )
}

/**
 * 高亮色选择器：莫奈取色与固定颜色分两组。
 * 莫奈组展示整套色板预览（primary/secondary/tertiary/container）+ 跟随壁纸说明；
 * 固定颜色组换行网格，圆点+名称不挤一行。两套样式共用。
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AccentColorRow(vm: SearchViewModel) {
    // 色点两套尺寸：小屏 46/36、大屏 54/42（外圈/内点），不连续缩放
    val largeScreen = LocalConfiguration.current.screenWidthDp >= 400
    val accentOuter = if (largeScreen) 54.dp else 46.dp
    val accentInner = if (largeScreen) 42.dp else 36.dp
    val accentScale = if (largeScreen) 1.17f else 1f
    Column(modifier = Modifier.fillMaxWidth()) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            val context = androidx.compose.ui.platform.LocalContext.current
            val dark = vm.themeMode == com.rulesearch.app.ThemeMode.DARK ||
                (vm.themeMode == com.rulesearch.app.ThemeMode.SYSTEM &&
                    androidx.compose.foundation.isSystemInDarkTheme())
            val scheme = if (dark) {
                androidx.compose.material3.dynamicDarkColorScheme(context)
            } else {
                androidx.compose.material3.dynamicLightColorScheme(context)
            }
            // 有背景图时莫奈源切到背景图，预览色点随之更新
            val bgMonet = rememberBackgroundMonet(
                vm.backgroundImage, vm.backgroundVersion, dark,
            )
            val selected = vm.accentColor == AccentColor.MONET
            Text(
                text = "莫奈取色",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.secondary,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (selected) {
                            MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)
                        } else {
                            Color.Transparent
                        }
                    )
                    .border(
                        if (selected) 2.dp else 1.dp,
                        if (selected) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.outline
                        },
                        RoundedCornerShape(16.dp),
                    )
                    .clickable { vm.setAccent(AccentColor.MONET) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                if (bgMonet != null) {
                    listOf(
                        bgMonet.primary, bgMonet.secondary,
                        bgMonet.tertiary, bgMonet.primaryContainer,
                    )
                } else {
                    listOf(
                        scheme.primary, scheme.secondary,
                        scheme.tertiary, scheme.primaryContainer,
                    )
                }.forEach { c ->
                    Box(
                        modifier = Modifier.size((26 * accentScale).dp).clip(CircleShape)
                            .background(c)
                            .border(1.dp, MiuixTheme.colorScheme.outline, CircleShape),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(
                        text = "莫奈",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (bgMonet != null) "跟随背景图，整套配色" else "跟随壁纸，整套配色",
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.secondary,
                    )
                }
                if (selected) {
                    Text(
                        text = "✓",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
        Text(
            text = "固定颜色",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.secondary,
        )
        // 整体与背景框分散对齐：固定 4 列等分填满框宽，按原顺序排列，
        // 末行占左列与上行对齐，不居中不挤左
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy((12 * accentScale).dp),
        ) {
          AccentColor.entries.filter { it != AccentColor.MONET }.chunked(4).forEach { rowAccents ->
            Row(modifier = Modifier.fillMaxWidth()) {
            rowAccents.forEach { accent ->
                val selected = vm.accentColor == accent
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                        .clickable { vm.setAccent(accent) }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    Box(
                        modifier = Modifier.size(accentOuter)
                            .border(
                                2.5.dp,
                                if (selected) {
                                    MiuixTheme.colorScheme.onSurface
                                } else {
                                    Color.Transparent
                                },
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier.size(accentInner)
                                .clip(CircleShape)
                                .background(
                                    accent.colorArgb?.let { Color(it) }
                                        // 默认色点须画真实默认高亮色（经典蓝/Miuix黑白），
                                        // 画 outline 浅灰与背景分不开像缺色（2026-12-27 用户反馈）
                                        ?: if (LocalUiStyle.current == UiStyle.HYPER) {
                                            if (LocalIsDark.current) Color(0xFFF2F2F4)
                                            else Color(0xFF141414)
                                        } else {
                                            Color(0xFF5B8DEF)
                                        }
                                )
                                .border(1.dp, MiuixTheme.colorScheme.outline, CircleShape),
                        )
                    }
                    Text(
                        text = accent.label,
                        fontSize = 12.sp,
                        color = if (selected) {
                            MiuixTheme.colorScheme.onSurface
                        } else {
                            MiuixTheme.colorScheme.secondary
                        },
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            repeat(4 - rowAccents.size) { Spacer(modifier = Modifier.weight(1f)) }
            }
          }
        }
    }
}

/** 全局背景图入口：选图/清除/遮罩强度，两套样式共用。 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun BackgroundImageGroup(vm: SearchViewModel) {
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) vm.setBackgroundImage(uri) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
                .clickable {
                    picker.launch(
                        androidx.activity.result.PickVisualMediaRequest(
                            androidx.activity.result.contract.ActivityResultContracts
                                .PickVisualMedia.ImageOnly
                        )
                    )
                }
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Icon(
                imageVector = MiuixIcons.Image,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp),
            )
            Column(modifier = Modifier.weight(1f).padding(start = 16.dp, end = 8.dp)) {
                Text(
                    text = "背景图",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (vm.backgroundImage != null) "已设置，点按更换" else "从相册选择，全局生效",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (vm.backgroundImage != null) {
                Text(
                    text = "清除",
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.clip(CircleShape)
                        .clickable { vm.clearBackgroundImage() }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
        if (vm.backgroundImage != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = 58.dp, end = 18.dp),
            ) {
                Text(
                    text = "遮罩",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.secondary,
                )
                androidx.compose.material3.Slider(
                    value = vm.backgroundMask,
                    onValueChange = { vm.updateBackgroundMask(it) },
                    valueRange = 0.2f..0.9f,
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    // 保持当前设计，只把拇指竖线缩短（默认约 44dp 高）
                    thumb = {
                        Box(
                            modifier = Modifier
                                .size(width = 4.dp, height = 24.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(MiuixTheme.colorScheme.primary),
                        )
                    },
                )
                Text(
                    text = "${(vm.backgroundMask * 100).toInt()}%",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.secondary,
                )
            }
        }
    }
}


/** 应用图标更换：主图标 + 8 款替代，activity-alias 启停切换，落盘当前选择。 */
private data class AppIconOption(
    val alias: String,
    val label: String,
    val foreground: Int,
    val background: Int,
)

@Composable
private fun AppIconGroup() {
    val context = LocalContext.current
    val options = remember {
        listOf(
            AppIconOption("IconMain", "浅蓝", R.drawable.ic_launcher_main_foreground, R.drawable.ic_launcher_main_background),
            AppIconOption("IconBlackgold", "黑金", R.drawable.ic_launcher_blackgold_foreground, R.drawable.ic_launcher_blackgold_background),
            AppIconOption("IconBluepurple", "蓝紫", R.drawable.ic_launcher_bluepurple_foreground, R.drawable.ic_launcher_bluepurple_background),
            AppIconOption("IconLightred", "浅红", R.drawable.ic_launcher_lightred_foreground, R.drawable.ic_launcher_lightred_background),
            AppIconOption("IconMint", "薄荷绿", R.drawable.ic_launcher_mint_foreground, R.drawable.ic_launcher_mint_background),
            AppIconOption("IconLightyellow", "浅黄", R.drawable.ic_launcher_lightyellow_foreground, R.drawable.ic_launcher_lightyellow_background),
            AppIconOption("IconLightblue", "深蓝", R.drawable.ic_launcher_lightblue_foreground, R.drawable.ic_launcher_lightblue_background),
            AppIconOption("IconLightgray", "浅灰", R.drawable.ic_launcher_lightgray_foreground, R.drawable.ic_launcher_lightgray_background),
            AppIconOption("IconLightrose", "浅玫红", R.drawable.ic_launcher_lightrose_foreground, R.drawable.ic_launcher_lightrose_background),
        )
    }
    val prefs = remember { context.getSharedPreferences("rulesearch", Context.MODE_PRIVATE) }
    var selected by remember {
        mutableStateOf(
            // 以系统实际启用的 alias 为准（备份恢复后 prefs 可能与系统脱节）
            options.firstOrNull { o ->
                val state = context.packageManager.getComponentEnabledSetting(
                    ComponentName(context, "com.rulesearch.app." + o.alias),
                )
                state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                    (o.alias == "IconMain" &&
                        state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
            }?.alias ?: prefs.getString("app_icon", "IconMain") ?: "IconMain",
        )
    }
    // 图标两套尺寸：小屏 54、大屏 64；整体与背景框分散对齐：
    // 固定 4 列等分填满框宽，按原顺序排列，末行占左列与上行对齐
    val largeScreen = LocalConfiguration.current.screenWidthDp >= 400
    val iconSize = if (largeScreen) 64.dp else 54.dp
    val iconScale = iconSize.value / 54f
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy((12 * iconScale).dp),
    ) {
      options.chunked(4).forEach { rowOptions ->
        Row(modifier = Modifier.fillMaxWidth()) {
        rowOptions.forEach { option ->
            val isSelected = selected == option.alias
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                    .clickable {
                        // 已选中也允许重apply：prefs 与系统脱节时点得回来
                        run {
                            val pm = context.packageManager
                            // 先启用目标再禁用其余，避免瞬间没有桌面入口
                            (listOf(option) + options.filter { it.alias != option.alias }).forEach { o ->
                                pm.setComponentEnabledSetting(
                                    ComponentName(context, "com.rulesearch.app." + o.alias),
                                    if (o.alias == option.alias) {
                                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                                    } else {
                                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                                    },
                                    PackageManager.DONT_KILL_APP,
                                )
                            }
                            prefs.edit().putString("app_icon", option.alias).apply()
                            selected = option.alias
                            Toast.makeText(context, "桌面图标已更换", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .padding(4.dp),
            ) {
                Box(
                    modifier = Modifier.size(iconSize)
                        .clip(RoundedCornerShape((15 * iconScale).dp))
                        .border(
                            2.5.dp,
                            if (isSelected) MiuixTheme.colorScheme.primary else Color.Transparent,
                            RoundedCornerShape((15 * iconScale).dp),
                        ),
                ) {
                    Image(
                        painter = painterResource(option.background),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Image(
                        painter = painterResource(option.foreground),
                        contentDescription = option.label,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Text(
                    text = option.label,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSelected) {
                        MiuixTheme.colorScheme.onSurface
                    } else {
                        MiuixTheme.colorScheme.secondary
                    },
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        repeat(4 - rowOptions.size) { Spacer(modifier = Modifier.weight(1f)) }
        }
      }
    }
}

/** 外观页澎湃版：SmallTitle 分组 + 图标说明行 + 粗单选圈。二级页不上大标题，标题保持现有样子。 */
@Composable
private fun AppearanceHyper(vm: SearchViewModel) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "外观",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 32.sp,
            modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 16.dp),
        )
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            val appearanceBlocks = listOf<@Composable () -> Unit>(
{
            SmallTitle(
                text = "样式",
                insideMargin = PaddingValues(start = 4.dp, top = 0.dp, bottom = 8.dp),
            )
            HyperGroupCard {
                UiStyle.entries.forEach { style ->
                    HyperMenuRow(
                        icon = if (style == UiStyle.HYPER) MiuixIcons.Theme else MiuixIcons.ListView,
                        title = style.label,
                        summary = if (style == UiStyle.HYPER) "分组卡片、单色图标" else "原有样式",
                        onClick = { vm.setStyle(style) },
                        trailing = { HyperRadio(selected = vm.uiStyle == style) },
                    )
                }
            }
},
{
            SmallTitle(
                text = "深浅模式",
                insideMargin = PaddingValues(start = 4.dp, top = 16.dp, bottom = 8.dp),
            )
            HyperGroupCard {
                ThemeModeDropdown(vm)
            }
},
{
            SmallTitle(
                text = "高亮色",
                insideMargin = PaddingValues(start = 4.dp, top = 16.dp, bottom = 8.dp),
            )
            HyperGroupCard {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    AccentColorRow(vm)
                }
            }
            // 字体：MiSans（默认）/ 系统字体，两种样式都生效
},
{
            SmallTitle(
                text = "字体",
                insideMargin = PaddingValues(start = 4.dp, top = 16.dp, bottom = 8.dp),
            )
            HyperGroupCard {
                AppFont.entries.forEach { font ->
                    HyperMenuRow(
                        icon = MiuixIcons.Edit,
                        title = font.label,
                        summary = font.summary,
                        onClick = { vm.setFont(font) },
                        trailing = { HyperRadio(selected = vm.appFont == font) },
                    )
                }
            }
},
{
            SmallTitle(
                text = "背景",
                insideMargin = PaddingValues(start = 4.dp, top = 16.dp, bottom = 8.dp),
            )
            HyperGroupCard {
                BackgroundImageGroup(vm)
            }
            // 玻璃效果：仅 Miuix 外观页有此组，经典样式不显示、不受影响
},
{
            SmallTitle(
                text = "玻璃效果",
                insideMargin = PaddingValues(start = 4.dp, top = 16.dp, bottom = 8.dp),
            )
            HyperGroupCard {
                com.rulesearch.app.GlassEffect.entries.forEach { effect ->
                    HyperMenuRow(
                        icon = when (effect) {
                            com.rulesearch.app.GlassEffect.OFF -> MiuixIcons.Sidebar
                            com.rulesearch.app.GlassEffect.BLUR -> MiuixIcons.Layers
                            com.rulesearch.app.GlassEffect.LIQUID -> MiuixIcons.Tune
                        },
                        title = effect.label,
                        summary = effect.summary,
                        onClick = { vm.setGlass(effect) },
                        trailing = { HyperRadio(selected = vm.glassEffect == effect) },
                    )
                }
                // 全局适配开关：开时搜索框/弹层等其他组件跟随玻璃，
                // 关时只有底栏/多选胶囊保持玻璃（保底形态）
                if (vm.glassEffect != com.rulesearch.app.GlassEffect.OFF) {
                    HyperMenuRow(
                        icon = MiuixIcons.Layers,
                        title = "全局适配",
                        summary = "搜索框、弹层等组件跟随玻璃效果",
                        onClick = { vm.updateGlassGlobal(!vm.glassGlobal) },
                        trailing = {
                            Switch(
                                checked = vm.glassGlobal,
                                onCheckedChange = { vm.updateGlassGlobal(it) },
                            )
                        },
                    )
                }
            }
},
{
            SmallTitle(
                text = "应用图标",
                insideMargin = PaddingValues(start = 4.dp, top = 16.dp, bottom = 8.dp),
            )
            HyperGroupCard {
                Box(modifier = Modifier.padding(16.dp)) {
                    AppIconGroup()
                }
            }
},
            )
            if (LocalLandscape.current) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                    Column(modifier = Modifier.weight(1f)) { appearanceBlocks.take(4).forEach { it() } }
                    Column(modifier = Modifier.weight(1f)) { appearanceBlocks.drop(4).forEach { it() } }
                }
            } else {
                appearanceBlocks.forEach { it() }
            }
            Spacer(modifier = Modifier.height(24.dp + LocalFloatingBarInset.current))
        }
    }
}

/**
 * 关于页（清聆关于页布局）：图标 + 名字 + 版本 + 简介 + 功能卡片 + 底部小字。
 */
@Composable
private fun AboutPage(vm: SearchViewModel, onLicense: () -> Unit) {
    val context = LocalContext.current
    val hyper = LocalUiStyle.current == UiStyle.HYPER
    // 小屏/大字体可滚动；内容至少一屏高，标语仍贴底
    androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val minContentHeight = maxHeight
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
    Column(modifier = Modifier.heightIn(min = minContentHeight)) {
        if (LocalLandscape.current) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
        if (hyper) {
            // D 居中版 + 融合 A：头图与图标同渐变，图标前景无框直接融入
            AboutGradientHeader()
        } else {
            // 经典样式简约居中：图标（同渐变底融入）+ 名 + 版本号在名下方
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_main_foreground),
                    contentDescription = null,
                    modifier = Modifier.size(88.dp).clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFFE8F0FF), Color(0xFFB3CCFF)),
                            ),
                        ),
                )
                Text(
                    text = "RuleSearch",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 16.dp),
                )
                Text(
                    text = BuildConfig.VERSION_NAME,
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
                }
                Column(modifier = Modifier.weight(1f)) {
        Spacer(modifier = Modifier.height(32.dp))
        // 功能卡片：开源许可 / 问题反馈
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .clip(glassCardShape(16.dp))
                .background(cardBackground())
                .glassEdge(glassCardShape(16.dp)),
        ) {
            MineMenuRow(
                title = "开源许可",
                onClick = onLicense,
            )
            Box(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp)
                    .height(0.5.dp).background(MiuixTheme.colorScheme.outline),
            )
            MineMenuRow(
                title = "GitHub 仓库",
                trailing = {
                    Text(
                        text = "Maomaokuxs/rulesearch",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.secondary,
                    )
                },
                onClick = {
                    try {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                "https://github.com/Maomaokuxs/rulesearch".toUri(),
                            ),
                        )
                    } catch (_: Exception) {
                        Toast.makeText(context, "无法打开浏览器", Toast.LENGTH_SHORT).show()
                    }
                },
            )
            Box(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp)
                    .height(0.5.dp).background(MiuixTheme.colorScheme.outline),
            )
            MineMenuRow(
                title = "问题反馈",
                trailing = {
                    Text(
                        text = "biyuanh@qq.com",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.secondary,
                    )
                },
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                        as android.content.ClipboardManager
                    clipboard.setPrimaryClip(
                        android.content.ClipData.newPlainText("email", "biyuanh@qq.com"),
                    )
                    Toast.makeText(context, "复制成功", Toast.LENGTH_SHORT).show()
                },
            )
        }
                }
            }
        } else {
        if (hyper) {
            // D 居中版 + 融合 A：头图与图标同渐变，图标前景无框直接融入
            AboutGradientHeader()
        } else {
            // 经典样式简约居中：图标（同渐变底融入）+ 名 + 版本号在名下方
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_main_foreground),
                    contentDescription = null,
                    modifier = Modifier.size(88.dp).clip(RoundedCornerShape(24.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFFE8F0FF), Color(0xFFB3CCFF)),
                            ),
                        ),
                )
                Text(
                    text = "RuleSearch",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 16.dp),
                )
                Text(
                    text = BuildConfig.VERSION_NAME,
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(32.dp))
        // 功能卡片：开源许可 / 问题反馈
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .clip(glassCardShape(16.dp))
                .background(cardBackground())
                .glassEdge(glassCardShape(16.dp)),
        ) {
            MineMenuRow(
                title = "开源许可",
                onClick = onLicense,
            )
            Box(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp)
                    .height(0.5.dp).background(MiuixTheme.colorScheme.outline),
            )
            MineMenuRow(
                title = "GitHub 仓库",
                trailing = {
                    Text(
                        text = "Maomaokuxs/rulesearch",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.secondary,
                    )
                },
                onClick = {
                    try {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                "https://github.com/Maomaokuxs/rulesearch".toUri(),
                            ),
                        )
                    } catch (_: Exception) {
                        Toast.makeText(context, "无法打开浏览器", Toast.LENGTH_SHORT).show()
                    }
                },
            )
            Box(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp)
                    .height(0.5.dp).background(MiuixTheme.colorScheme.outline),
            )
            MineMenuRow(
                title = "问题反馈",
                trailing = {
                    Text(
                        text = "biyuanh@qq.com",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.secondary,
                    )
                },
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                        as android.content.ClipboardManager
                    clipboard.setPrimaryClip(
                        android.content.ClipData.newPlainText("email", "biyuanh@qq.com"),
                    )
                    Toast.makeText(context, "复制成功", Toast.LENGTH_SHORT).show()
                },
            )
        }
        }
        Spacer(modifier = Modifier.weight(1f))
        // 标语放页面底部居中（2026-12-15 用户定 D 版）
        Text(
            text = "让搜索更简单",
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.secondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 28.dp),
        )
    }
    }
    }
}

/**
 * 关于页头图（D 居中版 + 融合 A，仅 Miuix）：图标居中、RuleSearch、
 * 版本号在名下方；头图底色与图标同渐变（浅 #E8F0FF->#B3CCFF，
 * 与 ic_launcher_main_background 一致），只画图标前景向量、无框无白边，
 * 图标与头图融为一体。深色换深蓝渐变降亮度，前景 R 仍可读。
 */
@Composable
private fun AboutGradientHeader() {
    val dark = LocalIsDark.current
    val brush = Brush.linearGradient(
        colors = if (dark) {
            listOf(Color(0xFF1D2F57), Color(0xFF2B4C9B))
        } else {
            listOf(Color(0xFFE8F0FF), Color(0xFFB3CCFF))
        },
        start = Offset.Zero,
        end = Offset(900f, 900f),
    )
    val titleColor = if (dark) Color.White else Color(0xFF1D2F57)
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(brush)
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_main_foreground),
            contentDescription = null,
            modifier = Modifier.size(96.dp),
        )
        Text(
            text = "RuleSearch",
            fontSize = 28.sp,
            fontWeight = FontWeight.ExtraBold,
            color = titleColor,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            text = BuildConfig.VERSION_NAME,
            fontSize = 14.sp,
            color = titleColor.copy(alpha = 0.65f),
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/**
 * 更新弹窗宿主：挂在应用根部，启动自动检查或手动检查有新版时底部弹出；
 * 已是最新 / 失败 Toast。手动检查不受提醒规则限制。
 */
@Composable
fun UpdateDialogHost(vm: SearchViewModel) {
    val context = LocalContext.current
    // 检查更新：有更新弹窗 / 已是最新 / 失败 Toast
    val updateState = vm.updateState
    when (updateState) {
        is com.rulesearch.app.UpdateState.Available -> {
            Dialog(
                onDismissRequest = { vm.resetUpdateState() },
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                SheetWindowBlur()
                var shown by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { shown = true }
                Box(
                    modifier = Modifier.fillMaxSize()
                        .clickable { vm.resetUpdateState() },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    AnimatedVisibility(
                        visible = shown,
                        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth()
                                // 全局玻璃适配：Dialog 独立窗口采不到页面，模拟压层保文字清晰
                                .glassSimulated(
                                    RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                                    cardBackground(),
                                )
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {}
                                .navigationBarsPadding()
                                .padding(horizontal = 22.dp)
                                .padding(top = 12.dp, bottom = 26.dp),
                        ) {
                            // 拖拽把手
                            Box(
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                                    .size(width = 40.dp, height = 5.dp)
                                    .clip(CircleShape)
                                    .background(MiuixTheme.colorScheme.outline),
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (updateState.reinstall) "重新下载安装" else "发现新版本",
                                    fontSize = 21.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Box(
                                    modifier = Modifier.clip(CircleShape)
                                        .background(MiuixTheme.colorScheme.primary)
                                        .padding(horizontal = 10.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        text = updateState.latest,
                                        color = MiuixTheme.colorScheme.onPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                            Text(
                                text = "当前版本 ${BuildConfig.VERSION_NAME}",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.secondary,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                            val noteItems = remember(updateState.notes) {
                                parseReleaseNotes(updateState.notes)
                            }
                            if (noteItems.isNotEmpty()) {
                                Column(
                                    modifier = Modifier.padding(top = 14.dp)
                                        .heightIn(max = 230.dp)
                                        .verticalScroll(rememberScrollState()),
                                ) {
                                    noteItems.forEachIndexed { index, item ->
                                        Row(
                                            modifier = Modifier.padding(
                                                top = if (index == 0) 0.dp else 10.dp,
                                            ),
                                        ) {
                                            Text(
                                                text = "•",
                                                fontSize = 14.sp,
                                                color = MiuixTheme.colorScheme.secondary,
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = item,
                                                fontSize = 14.sp,
                                                lineHeight = 22.sp,
                                                color = MiuixTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(18.dp))
                            when (val download = vm.downloadState) {
                                is com.rulesearch.app.DownloadState.Downloading -> {
                                    val percent = if (download.total > 0) {
                                        (download.downloaded * 100 / download.total).toInt()
                                    } else {
                                        0
                                    }
                                    Text(
                                        text = "正在下载 $percent% · " +
                                            "${formatMb(download.downloaded)} / ${formatMb(download.total)} MB" +
                                            if (download.source.isNotBlank()) " · ${download.source}" else "",
                                        fontSize = 13.sp,
                                        color = MiuixTheme.colorScheme.secondary,
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Box(
                                        modifier = Modifier.fillMaxWidth()
                                            .height(6.dp)
                                            .clip(CircleShape)
                                            .background(MiuixTheme.colorScheme.outline),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(
                                                    if (download.total > 0) {
                                                        download.downloaded.toFloat() / download.total
                                                    } else {
                                                        0f
                                                    },
                                                )
                                                .height(6.dp)
                                                .clip(CircleShape)
                                                .background(MiuixTheme.colorScheme.primary),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier.align(Alignment.CenterHorizontally)
                                            .clickable { vm.cancelDownload() }
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                    ) {
                                        Text(
                                            text = "取消",
                                            fontSize = 14.sp,
                                            color = MiuixTheme.colorScheme.secondary,
                                        )
                                    }
                                }
                                else -> {
                                    if (download is com.rulesearch.app.DownloadState.Error) {
                                        Text(
                                            text = "下载失败，请检查网络",
                                            fontSize = 13.sp,
                                            color = MiuixTheme.colorScheme.secondary,
                                            modifier = Modifier.padding(bottom = 12.dp),
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier.weight(1f)
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(MiuixTheme.colorScheme.secondaryContainer)
                                                .clickable { vm.resetUpdateState() }
                                                .padding(vertical = 15.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = "稍后",
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MiuixTheme.colorScheme.onSurface,
                                            )
                                        }
                                        Box(
                                            modifier = Modifier.weight(1f)
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(MiuixTheme.colorScheme.primary)
                                                .clickable {
                                                    when {
                                                        download is com.rulesearch.app.DownloadState.Done &&
                                                            download.version == updateState.latest ->
                                                            installApk(context, download.filePath)
                                                        updateState.apkUrl.isNotBlank() ->
                                                            vm.startDownload(
                                                                updateState.apkUrl,
                                                                updateState.apkName,
                                                                updateState.apkSize,
                                                                updateState.latest,
                                                                force = updateState.reinstall,
                                                            )
                                                        else -> {
                                                            vm.resetUpdateState()
                                                            context.startActivity(
                                                                Intent(
                                                                    Intent.ACTION_VIEW,
                                                                    updateState.url.toUri(),
                                                                ),
                                                            )
                                                        }
                                                    }
                                                }
                                                .padding(vertical = 15.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = when {
                                                    download is com.rulesearch.app.DownloadState.Done &&
                                                        download.version == updateState.latest ->
                                                        "立即安装"
                                                    download is com.rulesearch.app.DownloadState.Error ->
                                                        "重试"
                                                    updateState.apkUrl.isNotBlank() -> "立即下载"
                                                    else -> "去下载"
                                                },
                                                color = MiuixTheme.colorScheme.onPrimary,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                    if (!updateState.reinstall) Box(
                                        modifier = Modifier.align(Alignment.CenterHorizontally)
                                            .clickable { vm.skipThisVersion() }
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                    ) {
                                        Text(
                                            text = "跳过此版本",
                                            fontSize = 13.sp,
                                            color = MiuixTheme.colorScheme.secondary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        is com.rulesearch.app.UpdateState.UpToDate -> {
            androidx.compose.runtime.LaunchedEffect(Unit) {
                android.widget.Toast.makeText(context, "已是最新版本", android.widget.Toast.LENGTH_SHORT).show()
                vm.resetUpdateState()
            }
        }
        is com.rulesearch.app.UpdateState.Error -> {
            androidx.compose.runtime.LaunchedEffect(Unit) {
                android.widget.Toast.makeText(context, "检查失败，请稍后再试", android.widget.Toast.LENGTH_SHORT).show()
                vm.resetUpdateState()
            }
        }
        else -> {}
    }
}



/**
 * 「更新」二级页（B2）：状态卡（primary 底）+ 自动检查开关 + 更新日志（按版本折叠，
 * 默认只展开最新一版）。两套样式共用布局，组标题与开关行图标按样式区分。
 */
@Composable
private fun UpdatePage(vm: SearchViewModel) {
    val hyper = LocalUiStyle.current == UiStyle.HYPER
    LaunchedEffect(Unit) { vm.loadChangelog() }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        Text(
            text = "更新",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 32.sp,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 24.dp, top = 12.dp, bottom = 16.dp),
        )
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            // 状态卡
            Column(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MiuixTheme.colorScheme.primary)
                    .padding(20.dp),
            ) {
                Text(
                    text = "当前版本 ${BuildConfig.VERSION_NAME}",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onPrimary.copy(alpha = 0.65f),
                )
                Text(
                    text = when {
                        vm.hasNewVersion -> "有新版本 ${vm.knownLatest}"
                        vm.knownLatest.isNotBlank() -> "已是最新版本"
                        else -> "检查新版本"
                    },
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MiuixTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(top = 3.dp, bottom = 14.dp),
                )
                val checking = vm.updateState is com.rulesearch.app.UpdateState.Checking
                // 左「重新下载」半透明胶囊 + 右「检查更新」白按钮同排：
                // 同版本热修复重传时检查更新比不出新版，靠重新下载重下当前版本包
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier.weight(1f)
                            .clip(RoundedCornerShape(percent = 50))
                            .background(MiuixTheme.colorScheme.onPrimary.copy(alpha = 0.2f))
                            .clickable(
                                enabled = !checking &&
                                    vm.downloadState !is com.rulesearch.app.DownloadState.Downloading,
                            ) { vm.reinstallCurrentVersion() }
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "重新下载",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.onPrimary,
                        )
                    }
                    Box(
                        modifier = Modifier.weight(1f)
                            .clip(RoundedCornerShape(percent = 50))
                            .background(MiuixTheme.colorScheme.onPrimary)
                            .clickable(enabled = !checking) { vm.checkForUpdate() }
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (checking) "检查中…" else "检查更新",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.primary,
                        )
                    }
                }
            }

            // 设置组
            UpdateGroupTitle(text = "设置", hyper = hyper)
            Column(
                modifier = Modifier.fillMaxWidth()
                    .clip(glassCardShape(16.dp))
                    .background(cardBackground())
                    .glassEdge(glassCardShape(16.dp)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable { vm.updateAutoCheck(!vm.autoCheckUpdate) }
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (hyper) {
                        Icon(
                            imageVector = MiuixIcons.Refresh,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f)
                            .padding(start = if (hyper) 16.dp else 0.dp, end = 8.dp),
                    ) {
                        Text(
                            text = "自动检查更新",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "启动时提示新版本",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Switch(
                        checked = vm.autoCheckUpdate,
                        onCheckedChange = { vm.updateAutoCheck(it) },
                    )
                }
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 18.dp)
                        .height(0.5.dp)
                        .background(MiuixTheme.colorScheme.outline),
                )
                // 更新源下拉两档：自动（GitHub 为主、慢/失败切镜像）/ 仅镜像源
                top.yukonga.miuix.kmp.preference.WindowDropdownPreference(
                    title = "更新源",
                    summary = if (vm.updateSourceMode == UpdateSourceMode.MIRROR_ONLY)
                        "只走镜像源，不连 GitHub"
                    else "GitHub 优先，慢时切镜像",
                    items = UpdateSourceMode.entries.map { it.label },
                    selectedIndex = UpdateSourceMode.entries.indexOf(vm.updateSourceMode),
                    onSelectedIndexChange = {
                        vm.updateUpdateSourceMode(UpdateSourceMode.entries[it])
                    },
                    startAction = if (hyper) {
                        {
                            Icon(
                                imageVector = MiuixIcons.Layers,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    } else {
                        null
                    },
                    insideMargin = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                )
            }

            // 更新日志组（按版本折叠，默认只展开最新一版）
            UpdateGroupTitle(text = "更新日志", hyper = hyper)
            Column(
                modifier = Modifier.fillMaxWidth()
                    .clip(glassCardShape(16.dp))
                    .background(cardBackground())
                    .glassEdge(glassCardShape(16.dp)),
            ) {
                val changelog = vm.changelog
                when {
                    vm.changelogLoading && changelog == null -> Text(
                        text = "正在加载…",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.secondary,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp),
                    )
                    vm.changelogError || changelog == null -> Text(
                        text = "加载失败，点检查更新重试",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.secondary,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp),
                    )
                    changelog.isEmpty() -> Text(
                        text = "暂无更新日志",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.secondary,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp),
                    )
                    else -> {
                        var expandedTag by remember(changelog.first().tag) {
                            mutableStateOf<String?>(changelog.first().tag)
                        }
                        val logColumns = if (LocalLandscape.current) 2 else 1
                        changelog.chunked(logColumns).forEachIndexed { ci, chunk ->
                          if (ci > 0) {
                            Box(
                                modifier = Modifier.fillMaxWidth()
                                    .padding(horizontal = 18.dp)
                                    .height(0.5.dp)
                                    .background(MiuixTheme.colorScheme.outline),
                            )
                          }
                          Row(verticalAlignment = Alignment.Top) {
                          chunk.forEachIndexed { li, release ->
                            val index = ci * logColumns + li
                            Box(modifier = Modifier.weight(1f)) {
                            ChangelogItem(
                                vm = vm,
                                release = release,
                                isFirst = index == 0,
                                isLast = index == changelog.lastIndex,
                                expanded = expandedTag == release.tag,
                                onToggle = {
                                    expandedTag =
                                        if (expandedTag == release.tag) null else release.tag
                                },
                            )
                            }
                          }
                          if (chunk.size < logColumns) Box(modifier = Modifier.weight(1f))
                          }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp + LocalFloatingBarInset.current))
        }
    }
}

/** 更新页组标题：Miuix 用 SmallTitle，经典用 17sp Medium。 */
@Composable
private fun UpdateGroupTitle(text: String, hyper: Boolean) {
    if (hyper) {
        SmallTitle(
            text = text,
            insideMargin = PaddingValues(start = 4.dp, top = 16.dp, bottom = 8.dp),
        )
    } else {
        Text(
            text = text,
            fontWeight = FontWeight.Medium,
            fontSize = 17.sp,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
        )
    }
}

/** 更新日志一条：折叠头（版本号 + 标记 + 日期 + 箭头），展开显示说明条目。 */
@Composable
private fun ChangelogItem(
    vm: SearchViewModel,
    release: com.rulesearch.app.ReleaseInfo,
    isFirst: Boolean,
    isLast: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val isCurrent = com.rulesearch.app.compareVersions(
        BuildConfig.VERSION_NAME,
        release.tag,
    ) == 0
    val isNew = com.rulesearch.app.compareVersions(
        BuildConfig.VERSION_NAME,
        release.tag,
    ) > 0
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "changelog_arrow",
    )
    Column(modifier = Modifier.fillMaxWidth().animateContentSize()) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(
                    start = 18.dp,
                    end = 18.dp,
                    top = if (isFirst) 20.dp else 14.dp,
                    bottom = if (isLast && !expanded) 20.dp else 14.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = release.tag.trimStart('v'),
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MiuixTheme.colorScheme.onSurface,
            )
            if (isNew) {
                Box(
                    modifier = Modifier.padding(start = 8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFE5484D))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "新版本",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
            } else if (isCurrent) {
                Box(
                    modifier = Modifier.padding(start = 8.dp)
                        .clip(CircleShape)
                        .background(cardGray())
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "当前",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.secondary,
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            if (release.dateLabel.isNotEmpty()) {
                Text(
                    text = release.dateLabel,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.secondary,
                )
            }
            Icon(
                imageVector = MiuixIcons.ExpandMore,
                contentDescription = if (expanded) "收起" else "展开",
                tint = MiuixTheme.colorScheme.secondary,
                modifier = Modifier.padding(start = 6.dp).size(18.dp)
                    .rotate(arrowRotation),
            )
        }
        if (expanded) {
            val items = remember(release.notes) { parseReleaseNotes(release.notes) }
            Column(
                modifier = Modifier.fillMaxWidth()
                    .padding(
                        start = 18.dp,
                        end = 18.dp,
                        bottom = if (isLast) 20.dp else 14.dp,
                    ),
            ) {
                if (items.isEmpty()) {
                    Text(
                        text = "无更新说明",
                        fontSize = 13.5.sp,
                        color = MiuixTheme.colorScheme.secondary,
                    )
                } else {
                    items.forEachIndexed { index, item ->
                        Row(modifier = Modifier.padding(top = if (index == 0) 0.dp else 5.dp)) {
                            Text(
                                text = "•",
                                fontSize = 13.5.sp,
                                color = MiuixTheme.colorScheme.secondary,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = item,
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 开源许可条目。 */
private data class LicenseEntry(
    val name: String,
    val author: String,
    val license: String,
    val licenseText: String,
)

private const val APACHE_2_0_TEXT = """Apache License
Version 2.0, January 2004
http://www.apache.org/licenses/

TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION

1. Definitions.

"License" shall mean the terms and conditions for use, reproduction,
and distribution as defined by Sections 1 through 9 of this document.

"Licensor" shall mean the copyright owner or entity authorized by
the copyright owner that is granting the License.

"Legal Entity" shall mean the union of the acting entity and all
other entities that control, are controlled by, or are under common
control with that entity. For the purposes of this definition,
"control" means (i) the power, direct or indirect, to cause the
direction or management of such entity, whether by contract or
otherwise, or (ii) ownership of fifty percent (50%) or more of the
outstanding shares, or (iii) beneficial ownership of such entity.

"You" (or "Your") shall mean an individual or Legal Entity
exercising permissions granted by this License.

"Source" form shall mean the preferred form for making modifications,
including but not limited to software source code, documentation
source, and configuration files.

"Object" form shall mean any form resulting from mechanical
transformation or translation of a Source form, including but not
limited to compiled object code, generated documentation,
and conversions to other media types.

"Work" shall mean the work of authorship, whether in Source or
Object form, made available under the License, as indicated by a
copyright notice that is included in or attached to the work
(an example is provided in the Appendix below).

"Derivative Works" shall mean any work, whether in Source or Object
form, that is based on (or derived from) the Work and for which the
editorial revisions, annotations, elaborations, or other modifications
represent, as a whole, an original work of authorship. For the purposes
of this License, Derivative Works shall not include works that remain
separable from, or merely link (or bind by name) to the interfaces of,
the Work and Derivative Works thereof.

"Contribution" shall mean any work of authorship, including
the original version of the Work and any modifications or additions
to that Work or Derivative Works thereof, that is intentionally
submitted to Licensor for inclusion in the Work by the copyright owner
or by an individual or Legal Entity authorized to submit on behalf of
the copyright owner. For the purposes of this definition, "submitted"
means any form of electronic, verbal, or written communication sent
to the Licensor or its representatives, including but not limited to
communication on electronic mailing lists, source code control systems,
and issue tracking systems that are managed by, or on behalf of, the
Licensor for the purpose of discussing and improving the Work, but
excluding communication that is conspicuously marked or otherwise
designated in writing by the copyright owner as "Not a Contribution."

"Contributor" shall mean Licensor and any individual or Legal Entity
on behalf of whom a Contribution has been received by Licensor.

2. Grant of Copyright License. Subject to the terms and conditions of
this License, each Contributor hereby grants to You a perpetual,
worldwide, non-exclusive, no-charge, royalty-free, irrevocable
copyright license to reproduce, prepare Derivative Works of,
publicly display, publicly perform, sublicense, and distribute the
Work and such Derivative Works in Source or Object form.

3. Grant of Patent License. Subject to the terms and conditions of
this License, each Contributor hereby grants to You a perpetual,
worldwide, non-exclusive, no-charge, royalty-free, irrevocable
(except as stated in this section) patent license to make, have made,
use, offer to sell, sell, import, and otherwise transfer the Work,
where such license applies only to those patent claims licensable
by such Contributor that are necessarily infringed by their
Contribution(s) alone or by combination of their Contribution(s)
with the Work to which such Contribution(s) was submitted. If You
institute patent litigation against any entity (including a
cross-claim or counterclaim in a lawsuit) alleging that the Work
or a Contribution incorporated within the Work constitutes direct
or contributory patent infringement, then any patent licenses
granted to You under this License for that Work shall terminate
as of the date such litigation is filed.

4. Redistribution. You may reproduce and distribute copies of the
Work or Derivative Works thereof in any medium, with or without
modifications, and in Source or Object form, provided that You
meet the following conditions:

(a) You must give any other recipients of the Work or
Derivative Works a copy of this License; and

(b) You must cause any modified files to carry prominent notices
stating that You changed the files; and

(c) You must retain, in the Source form of any Derivative Works
that You distribute, all copyright, patent, trademark, and
attribution notices from the Source form of the Work,
excluding those notices that do not pertain to any part of
the Derivative Works; and

(d) If the Work includes a "NOTICE" text file as part of its
distribution, then any Derivative Works that You distribute must
include a readable copy of the attribution notices contained
within such NOTICE file, excluding those notices that do not
pertain to any part of the Derivative Works, in at least one
of the following places: within a NOTICE text file distributed
as part of the Derivative Works; within the Source form or
documentation, if provided along with the Derivative Works; or,
within a display generated by the Derivative Works, if and
wherever such third-party notices normally appear. The contents
of the NOTICE file are for informational purposes only and
do not modify the License. You may add Your own attribution
notices within Derivative Works that You distribute, alongside
or as an addendum to the NOTICE text from the Work, provided
that such additional attribution notices cannot be construed
as modifying the License.

You may add Your own copyright statement to Your modifications and
may provide additional or different license terms and conditions
for use, reproduction, or distribution of Your modifications, or
for any such Derivative Works as a whole, provided Your use,
reproduction, or distribution of the Work otherwise complies with
the conditions stated in this License.

5. Submission of Contributions. Unless You explicitly state otherwise,
any Contribution intentionally submitted for inclusion in the Work
by You to the Licensor shall be under the terms and conditions of
this License, without any additional terms or conditions.
Notwithstanding the above, nothing herein shall supersede or modify
the terms of any separate license agreement you may have executed
with Licensor regarding such Contributions.

6. Trademarks. This License does not grant permission to use the trade
names, trademarks, service marks, or product names of the Licensor,
except as required for reasonable and customary use in describing the
origin of the Work and reproducing the content of the NOTICE file.

7. Disclaimer of Warranty. Unless required by applicable law or
agreed to in writing, Licensor provides the Work (and each
Contributor provides its Contributions) on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or
implied, including, without limitation, any warranties or conditions
of TITLE, NON-INFRINGEMENT, MERCHANTABILITY, or FITNESS FOR A
PARTICULAR PURPOSE. You are solely responsible for determining the
appropriateness of using or redistributing the Work and assume any
risks associated with Your exercise of permissions under this License.

8. Limitation of Liability. In no event and under no legal theory,
whether in tort (including negligence), contract, or otherwise,
unless required by applicable law (such as deliberate and grossly
negligent acts) or agreed to in writing, shall any Contributor be
liable to You for damages, including any direct, indirect, incidental,
special, exemplary, or consequential damages (including, but not
limited to, procurement of substitute goods or services; loss of use,
data, or profits; or business interruption) however caused and on any
theory of liability, whether in contract, strict liability, or tort
(including negligence or otherwise) arising in any way out of the use
or inability to use the Work (including but not limited to any
liability arising from Your use of any third-party software or
services), even if such Contributor has been advised of the
possibility of such damages.

9. Accepting Warranty or Additional Liability. While redistributing
the Work or Derivative Works thereof, You may choose to offer,
and charge a fee for, acceptance of support, warranty, indemnity,
or other liability obligations and/or rights consistent with this
License. However, in accepting such obligations, You may act only
on Your own behalf and on Your sole responsibility, not on behalf
of any other Contributor, and only if You agree to indemnify,
defend, and hold each Contributor harmless for any liability
incurred by, or claims asserted against, such Contributor by reason
of your accepting any such warranty or additional liability.

END OF TERMS AND CONDITIONS

APPENDIX: How to apply the Apache License to your work.

To apply the Apache License to your work, attach the following
boilerplate notice, with the fields enclosed by brackets "[]"
replaced with your own identifying information. (Don't include
the brackets!)  The text should be enclosed in the appropriate
comment syntax for the file format. We also recommend that a
file or class name and description of purpose be included on the
same "printed page" as the copyright notice for easier
identification within third-party archives.

Copyright [yyyy] [name of copyright owner]

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License."""

private const val MIT_TEXT = """MIT License

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE."""

private const val CHAQUOPY_TEXT = """Chaquopy License

Chaquopy is free for open-source projects and for personal use.
Commercial use requires a Chaquopy license.

See https://chaquo.com/chaquopy/ for the full license terms
and pricing."""

private const val MISANS_TEXT = """MiSans 字体知识产权许可协议

本应用使用了 MiSans 字体（小米科技有限责任公司）。
许可方授予不可转让、非独占、免版税、可撤销的全球性版权许可，
前提是：在软件中明确注明使用了 MiSans 字体；不得改编或二次开发
MiSans 字体及其组件；不得单独租赁、再许可、赠予、出借或进一步
分发字体软件或其副本。使用 MiSans 创作的应用有权分发或出售。

完整协议见 https://hyperos.mi.com/font/"""

/** 开源许可列表（按实际依赖，见 app/build.gradle.kts）。 */
private fun licenseEntries(): List<LicenseEntry> = listOf(
    LicenseEntry("Miuix", "YuKongA", "Apache-2.0", APACHE_2_0_TEXT),
    LicenseEntry("Kotlin", "JetBrains", "Apache-2.0", APACHE_2_0_TEXT),
    LicenseEntry("Jetpack Compose", "Google", "Apache-2.0", APACHE_2_0_TEXT),
    LicenseEntry("AndroidX Core", "Google", "Apache-2.0", APACHE_2_0_TEXT),
    LicenseEntry("AndroidX Lifecycle", "Google", "Apache-2.0", APACHE_2_0_TEXT),
    LicenseEntry("AndroidX Activity", "Google", "Apache-2.0", APACHE_2_0_TEXT),
    LicenseEntry("Material 3", "Google", "Apache-2.0", APACHE_2_0_TEXT),
    LicenseEntry("Material Icons Core", "Google", "Apache-2.0", APACHE_2_0_TEXT),
    LicenseEntry("Compose Animation", "Google", "Apache-2.0", APACHE_2_0_TEXT),
    LicenseEntry("Haze", "Chris Banes", "Apache-2.0", APACHE_2_0_TEXT),
    LicenseEntry("Backdrop（液态玻璃）", "Kyant", "Apache-2.0", APACHE_2_0_TEXT),
    LicenseEntry("requests", "Kenneth Reitz", "Apache-2.0", APACHE_2_0_TEXT),
    LicenseEntry("BeautifulSoup4", "Leonard Richardson", "MIT", MIT_TEXT),
    LicenseEntry("soupsieve", "Isaac Muse", "MIT", MIT_TEXT),
    LicenseEntry("PyYAML", "Kirill Simonov", "MIT", MIT_TEXT),
    LicenseEntry("urllib3", "Andrey Petrov", "MIT", MIT_TEXT),
    LicenseEntry("charset-normalizer", "Ahmed R. TAHRI", "MIT", MIT_TEXT),
    LicenseEntry("certifi", "Kenneth Reitz", "MPL-2.0", "Mozilla Public License Version 2.0\nSee https://www.mozilla.org/MPL/2.0/ for the full license text."),
    LicenseEntry("idna", "Kim Davies", "BSD-3-Clause", "BSD 3-Clause License\nSee https://github.com/kjd/idna/blob/develop/LICENSE.rst for the full license text."),
    LicenseEntry("Python", "Python Software Foundation", "PSF-2.0", "Python Software Foundation License Version 2\nSee https://docs.python.org/3/license.html for the full license text."),
    LicenseEntry("Chaquopy", "Chaquopy Ltd", "Chaquopy License", CHAQUOPY_TEXT),
    LicenseEntry("MiSans 字体", "小米科技有限责任公司", "MiSans 字体许可", MISANS_TEXT),
)

/**
 * 开源许可页：按许可证分组，点行进详情页看完整许可文本。
 */
@Composable
private fun LicensePage(onEntryClick: (LicenseEntry) -> Unit) {
    val groups = licenseEntries().groupBy { it.license }
    val order = listOf("Apache-2.0", "MIT", "MPL-2.0", "BSD-3-Clause", "PSF-2.0", "Chaquopy License", "MiSans 字体许可")
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "开源许可",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 32.sp,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 24.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
        )
        val licLandscape = LocalLandscape.current
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(bottom = 24.dp + LocalFloatingBarInset.current),
        ) {
            val licenseKeys = (order + (groups.keys - order.toSet())).filter { groups[it] != null }
            val licColumns = if (licLandscape) 2 else 1
            for (keyChunk in licenseKeys.chunked(licColumns)) {
                item {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                for (license in keyChunk) {
                val entries = groups[license] ?: continue
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = license,
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.secondary,
                        modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .clip(glassCardShape(16.dp))
                            .background(cardBackground())
                            .glassEdge(glassCardShape(16.dp)),
                    ) {
                        entries.forEachIndexed { i, e ->
                            if (i > 0) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp)
                                        .height(0.5.dp).background(MiuixTheme.colorScheme.outline),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)
                                    .clickable { onEntryClick(e) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = e.name,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = e.author,
                                        fontSize = 14.sp,
                                        color = MiuixTheme.colorScheme.secondary,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                                Text(
                                    text = "〉",
                                    fontSize = 14.sp,
                                    color = MiuixTheme.colorScheme.secondary,
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                        }
                    }
                }
                }
                if (keyChunk.size < licColumns) Box(modifier = Modifier.weight(1f))
                }
                }
            }
        }
    }
}

/** 许可详情页：完整许可文本。 */
@Composable
private fun LicenseDetailPage(entry: LicenseEntry) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = entry.name,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 32.sp,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 24.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
        )
        Text(
            text = entry.license,
            fontSize = 13.sp,
            color = MiuixTheme.colorScheme.secondary,
            modifier = Modifier.padding(start = 24.dp, bottom = 12.dp),
        )
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f)
                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                .clip(glassCardShape(16.dp))
                .background(cardBackground())
                .glassEdge(glassCardShape(16.dp))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Text(
                text = entry.licenseText,
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onSurface,
            )
        }
    }
}

/** 赞助页：说明 + 微信赞赏码整图卡片 + 保存到相册。两套样式共用，深色下图片保持白底原图。 */
@Composable
private fun SponsorPage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Column(
        modifier = Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Text(
            text = "赞助支持",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 32.sp,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 24.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
        )
        if (LocalLandscape.current) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
        Spacer(modifier = Modifier.height(18.dp))
        // 赞赏码整图卡片：图内自带感谢语与黄底，不裁剪
        Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .shadow(8.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White),
        ) {
            Image(
                painter = painterResource(R.drawable.sponsor_qr),
                contentDescription = "微信赞赏码",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            )
        }
                }
                Column(modifier = Modifier.weight(1f)) {
        Text(
            text = "RuleSearch 是免费开源的，规则也由作者长期维护。" +
                "如果它帮到了你，欢迎请作者喝杯咖啡，金额随意，感谢支持。",
            fontSize = 15.sp,
            lineHeight = 24.sp,
            color = MiuixTheme.colorScheme.secondary,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Box(
            modifier = Modifier.fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 20.dp)
                .height(52.dp)
                .clip(RoundedCornerShape(50))
                .background(MiuixTheme.colorScheme.primary)
                .clickable {
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { saveSponsorImage(context) }
                        val msg = when (result) {
                            SponsorSaveResult.GALLERY -> "已保存到相册"
                            SponsorSaveResult.APP_DIR -> "已保存到应用目录"
                            SponsorSaveResult.FAILED -> "保存失败，请重试"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "保存图片到相册",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onPrimary,
            )
        }
        Text(
            text = "保存后打开微信扫一扫，从相册选取即可",
            fontSize = 13.sp,
            color = MiuixTheme.colorScheme.secondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 24.dp + LocalFloatingBarInset.current),
        )
                }
            }
        } else {
        Text(
            text = "RuleSearch 是免费开源的，规则也由作者长期维护。" +
                "如果它帮到了你，欢迎请作者喝杯咖啡，金额随意，感谢支持。",
            fontSize = 15.sp,
            lineHeight = 24.sp,
            color = MiuixTheme.colorScheme.secondary,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(modifier = Modifier.height(18.dp))
        // 赞赏码整图卡片：图内自带感谢语与黄底，不裁剪
        Box(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .shadow(8.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White),
        ) {
            Image(
                painter = painterResource(R.drawable.sponsor_qr),
                contentDescription = "微信赞赏码",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
            )
        }
        Box(
            modifier = Modifier.fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 20.dp)
                .height(52.dp)
                .clip(RoundedCornerShape(50))
                .background(MiuixTheme.colorScheme.primary)
                .clickable {
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { saveSponsorImage(context) }
                        val msg = when (result) {
                            SponsorSaveResult.GALLERY -> "已保存到相册"
                            SponsorSaveResult.APP_DIR -> "已保存到应用目录"
                            SponsorSaveResult.FAILED -> "保存失败，请重试"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "保存图片到相册",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onPrimary,
            )
        }
        Text(
            text = "保存后打开微信扫一扫，从相册选取即可",
            fontSize = 13.sp,
            color = MiuixTheme.colorScheme.secondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 24.dp + LocalFloatingBarInset.current),
        )
        }
    }
}

private enum class SponsorSaveResult { GALLERY, APP_DIR, FAILED }

/**
 * 把赞赏码图片写入相册。Android 10+ 走 MediaStore 免权限；
 * 低版本先试公共相册目录（需存储权限），不行退到应用专属目录，不崩。
 */
private fun saveSponsorImage(context: Context): SponsorSaveResult {
    val name = "sponsor_qr_" +
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".jpg"
    val bytes = try {
        context.resources.openRawResource(R.drawable.sponsor_qr).use { it.readBytes() }
    } catch (e: Exception) {
        return SponsorSaveResult.FAILED
    }
    if (Build.VERSION.SDK_INT >= 29) {
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values,
            ) ?: return SponsorSaveResult.FAILED
            try {
                val out = context.contentResolver.openOutputStream(uri)
                    ?: throw IllegalStateException("openOutputStream null")
                out.use { it.write(bytes) }
            } catch (e: Exception) {
                // 写失败删掉 pending 条目，不在相册留残留
                try { context.contentResolver.delete(uri, null, null) } catch (_: Exception) {}
                throw e
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
            SponsorSaveResult.GALLERY
        } catch (e: Exception) {
            SponsorSaveResult.FAILED
        }
    }
    try {
        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        if (dir != null && (dir.exists() || dir.mkdirs())) {
            val file = File(dir, name)
            FileOutputStream(file).use { it.write(bytes) }
            context.sendBroadcast(
                Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(file)),
            )
            return SponsorSaveResult.GALLERY
        }
    } catch (e: Exception) {
        // 无存储权限等情况：退到应用专属目录
    }
    return try {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
            ?: return SponsorSaveResult.FAILED
        FileOutputStream(File(dir, name)).use { it.write(bytes) }
        SponsorSaveResult.APP_DIR
    } catch (e: Exception) {
        SponsorSaveResult.FAILED
    }
}

/** 把 Release markdown 说明拆成条目：去掉标题行与 markdown 符号，条目逐条列出。 */
private fun parseReleaseNotes(notes: String): List<String> {
    return notes.lines()
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
        .map { line ->
            line.replace(Regex("^\\d+[.、)]\\s*"), "")
                .removePrefix("- ").removePrefix("* ")
                .replace(Regex("\\[([^]]+)]\\([^)]+\\)"), "$1")
                .replace("`", "")
                .replace("**", "")
                .trim()
        }
        .filter { it.isNotEmpty() }
}

/** 字节转 MB 文本（一位小数）。 */
private fun formatMb(bytes: Long): String =
    String.format(Locale.US, "%.1f", bytes / 1048576.0)

/** 安装已下载的更新包；未授权安装未知应用时先跳系统设置授权。 */
private fun installApk(context: Context, filePath: String) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        !context.packageManager.canRequestPackageInstalls()
    ) {
        Toast.makeText(context, "请允许安装未知应用后，回来再点安装", Toast.LENGTH_LONG).show()
        context.startActivity(
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return
    }
    try {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            File(filePath),
        )
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (e: Exception) {
        Toast.makeText(context, "安装包打开失败，请重新下载", Toast.LENGTH_SHORT).show()
    }
}

/**
 * 数据备份与恢复入口：导出备份（SAF 选位置）/ 导入恢复（选 zip，
 * 确认覆盖后恢复，成功提示重启）。只备用户数据。
 */
private var backupExport: (() -> Unit)? = null
private var backupImport: (() -> Unit)? = null

/** 备份二级页：导出备份 + 导入恢复集合一页（2026-12-15 用户定）。 */
@Composable
private fun BackupPage(vm: SearchViewModel) {
    val hyper = LocalUiStyle.current == UiStyle.HYPER
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "备份",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 32.sp,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 8.dp, top = 8.dp),
        )
        BackupSection(vm, hyper = hyper)
    }
}

@Composable
private fun BackupSection(vm: SearchViewModel, hyper: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingImport by remember { mutableStateOf<ByteArray?>(null) }
    var showRestart by remember { mutableStateOf(false) }
    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_LONG).show()

    val exportPicker = rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts
            .CreateDocument("application/zip"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val stream = context.contentResolver.openOutputStream(uri, "wt")
                        ?: return@withContext false
                    stream.use { it.write(vm.exportBackupZip()) }
                    true
                } catch (e: Exception) {
                    false
                }
            }
            toast(if (ok) "备份已导出" else "导出失败")
        }
    }
    val importPicker = rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytes = withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)?.readBytes()
                } catch (e: Exception) {
                    null
                }
            }
            if (bytes == null || bytes.isEmpty()) {
                toast("文件读取失败")
            } else {
                pendingImport = bytes
            }
        }
    }
    val stamp = remember {
        java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US)
            .format(java.util.Date())
    }
    val onExport = { exportPicker.launch("rulesearch_backup_$stamp.zip") }
    val onImport = { importPicker.launch("application/zip") }

    backupExport = onExport
    backupImport = onImport
    if (hyper && LocalLandscape.current) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                HyperGroupCard {
                    HyperMenuRow(icon = MiuixIcons.Layers, title = "导出备份", summary = "规则/收藏/设置等用户数据", onClick = onExport)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                HyperGroupCard {
                    HyperMenuRow(icon = MiuixIcons.Refresh, title = "导入恢复", summary = "从备份 zip 恢复数据", onClick = onImport)
                }
            }
        }
    } else if (hyper) {
        HyperGroupCard {
            HyperMenuRow(
                icon = MiuixIcons.Layers,
                title = "导出备份",
                summary = "规则/收藏/设置等用户数据",
                onClick = onExport,
            )
            HyperMenuRow(
                icon = MiuixIcons.Refresh,
                title = "导入恢复",
                summary = "从备份 zip 恢复数据",
                onClick = onImport,
            )
        }
    } else if (LocalLandscape.current) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                MineCard(onClick = null) {
                    MineMenuRow(title = "导出备份", trailing = { Text(text = "用户数据", fontSize = 14.sp, color = MiuixTheme.colorScheme.secondary) }, onClick = onExport)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                MineCard(onClick = null) {
                    MineMenuRow(title = "导入恢复", trailing = null, onClick = onImport)
                }
            }
        }
    } else {
        MineCard(onClick = null) {
            MineMenuRow(
                title = "导出备份",
                trailing = {
                    Text(
                        text = "用户数据",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.secondary,
                    )
                },
                onClick = onExport,
            )
            Box(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp)
                    .height(0.5.dp).background(MiuixTheme.colorScheme.outline),
            )
            MineMenuRow(title = "导入恢复", trailing = null, onClick = onImport)
        }
    }

    if (pendingImport != null) {
        Dialog(onDismissRequest = { pendingImport = null }) {
            SheetWindowBlur()
            top.yukonga.miuix.kmp.basic.Card(
                modifier = Modifier.fillMaxWidth(),
                colors = glassCardColors(),
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "导入恢复",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "恢复将覆盖现有规则、收藏、历史与设置，确定继续吗？",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.secondary,
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "取消",
                            fontSize = 15.sp,
                            color = MiuixTheme.colorScheme.secondary,
                            modifier = Modifier.clickable { pendingImport = null }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                        Text(
                            text = "恢复",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.clickable {
                                val bytes = pendingImport
                                pendingImport = null
                                if (bytes != null) {
                                    scope.launch {
                                        val (ok, msg) = vm.importBackupZip(bytes)
                                        toast(msg)
                                        if (ok) showRestart = true
                                    }
                                }
                            }.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
    if (showRestart) {
        // 恢复后必须重启：旧内存状态继续用会把恢复数据覆盖回去，不给稍后
        Dialog(onDismissRequest = { }) {
            SheetWindowBlur()
            top.yukonga.miuix.kmp.basic.Card(
                modifier = Modifier.fillMaxWidth(),
                colors = glassCardColors(),
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "恢复完成",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "重启应用后恢复的数据生效。",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.secondary,
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "立即重启",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.clickable {
                                val intent = context.packageManager
                                    .getLaunchIntentForPackage(context.packageName)
                                intent?.addFlags(
                                    Intent.FLAG_ACTIVITY_NEW_TASK or
                                        Intent.FLAG_ACTIVITY_CLEAR_TASK,
                                )
                                context.startActivity(intent)
                                kotlin.system.exitProcess(0)
                            }.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

