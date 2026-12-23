package com.rulesearch.app.ui

import android.content.Intent
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Share
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rulesearch.app.SearchResultUi
import com.rulesearch.app.SearchViewModel
import com.rulesearch.app.SortMode
import com.rulesearch.app.UiStyle
import java.util.Locale
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 结果页：流式出结果（进度条 + 状态行 + 卡片逐条入场）+ 顶部筛选入口（无 FAB）。 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun ResultsView(
    vm: SearchViewModel,
    onSearchBoxClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedContentScope,
    onResultClick: (SearchResultUi) -> Unit,
) {
    var showFilterSheet by remember { mutableStateOf(false) }
    val keyword = vm.searchedKeyword.ifBlank { vm.keyword }
    val hyper = LocalUiStyle.current == UiStyle.HYPER
    val floating = LocalFloatingBarInset.current > 0.dp
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    // 多选时按返回：先退出多选，不退出结果页（两种样式都生效）
    BackHandler(enabled = LocalPageActive.current && vm.selectionMode) { vm.toggleSelectionMode() }

    // 网盘/磁力子 pager：左滑先切子页，到磁力再左滑才交给外层标签 pager；
    // 分段控件点击与滑动双向同步
    val subPagerState = rememberPagerState(pageCount = { 2 })
    val scope = rememberCoroutineScope()
    LaunchedEffect(subPagerState.currentPage) {
        if (vm.selectedTab != subPagerState.currentPage) {
            vm.selectTab(subPagerState.currentPage)
        }
    }
    // 子 pager 滑动期间通知 VM 暂缓结果上屏，停稳后一次刷新，
    // 避免涌现期切网盘/磁力时两页列表 diff 与切换动画抢帧。
    LaunchedEffect(subPagerState) {
        snapshotFlow { subPagerState.isScrollInProgress }.collect { scrolling ->
            vm.setResultPagerScrolling(scrolling)
        }
    }
    DisposableEffect(Unit) {
        onDispose { vm.setResultPagerScrolling(false) }
    }
    LaunchedEffect(vm.selectedTab) {
        if (subPagerState.currentPage != vm.selectedTab &&
            !subPagerState.isScrollInProgress
        ) {
            subPagerState.animateScrollToPage(vm.selectedTab)
        }
    }

    // 悬浮模式：多选功能借用胶囊（复制所选 / 分享 / 退出），不再叠底部操作条
    RegisterCapsuleSelection(
        active = vm.selectionMode,
        selection = CapsuleSelection(
            signature = "results:${vm.selectedUrls.hashCode()}:${vm.selectedUrls.size}",
            countText = "已选 ${vm.selectedUrls.size}",
            actions = listOf(
                CapsuleAction(
                    label = "复制",
                    icon = MiuixIcons.Copy,
                    enabled = vm.selectedUrls.isNotEmpty(),
                    kind = CapsuleActionKind.PRIMARY,
                ) {
                    val text = vm.selectedResults().joinToString("\n") { it.url }
                    clipboard.setText(AnnotatedString(text))
                    Toast.makeText(context, "复制成功", Toast.LENGTH_SHORT).show()
                },
                CapsuleAction(
                    label = "分享",
                    icon = MiuixIcons.Share,
                    enabled = vm.selectedUrls.isNotEmpty(),
                ) {
                    val text = vm.selectedResults().joinToString("\n\n") { "${it.title}\n${it.url}" }
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(Intent.createChooser(intent, "分享链接"))
                },
            ),
            onExit = { vm.toggleSelectionMode() },
        ),
    )

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        // 顶栏搜索框：静态展示，点开独立搜索页；与搜索页输入框共享元素过渡
        // 漏斗筛选按钮：无底灰色线形图标，有筛选条件时染主色
        val filterActive = vm.sortMode != SortMode.DEFAULT ||
            vm.hiddenPanBrands.isNotEmpty() || vm.onlyReachable ||
            vm.sizeFilter != com.rulesearch.app.SizeFilter.ALL ||
            vm.timeFilter != com.rulesearch.app.TimeFilter.ALL
        val landscape = LocalLandscape.current
        if (landscape) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 16.dp).padding(top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChristmasTitle(
                    text = "搜索",
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(end = 20.dp),
                )
                SearchBoxStatic(
                    displayText = keyword,
                    onClick = onSearchBoxClick,
                    modifier = Modifier.weight(1f),
                    boxH = 48.dp,
                    showFunnel = true,
                    funnelActive = filterActive,
                    onFunnelClick = { showFilterSheet = true },
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                )
            }
        } else {
        SearchBoxStatic(
            displayText = keyword,
            onClick = onSearchBoxClick,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp),
            boxH = 48.dp,
            showFunnel = true,
            funnelActive = filterActive,
            onFunnelClick = { showFilterSheet = true },
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
        )
        }
        // 多选模式指示行：已选 N 17sp 加粗 + 右取消 15sp 主色（悬浮时胶囊已显示，不重复）
        if (vm.selectionMode && !floating) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "已选 ${vm.selectedUrls.size}",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier.clip(CircleShape)
                        .clickable { vm.toggleSelectionMode() }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "取消",
                        fontSize = 15.sp,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
            }
        }

        if (vm.error != null && vm.results.isNotEmpty()) {
            Text(
                text = vm.error.orEmpty(),
                color = MiuixTheme.colorScheme.secondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        when {
            vm.error != null && vm.results.isEmpty() -> {
                Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (vm.results.isNotEmpty()) {
                        SegmentedControl(
                            tabs = vm.groupedResults.map { (title, list) -> "$title ${list.size}" },
                            selectedIndex = vm.selectedTab,
                            onSelect = { i -> scope.launch { subPagerState.animateScrollToPage(i) } },
                            modifier = Modifier.fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(top = 12.dp),
                        )
                    }
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "出错：" + vm.error.orEmpty(),
                            color = MiuixTheme.colorScheme.secondary,
                            fontSize = 14.sp,
                        )
                    }
                }
            }
            else -> Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                // 分段控件：两组恒定，流式搜索中计数实时涨
                SegmentedControl(
                    tabs = vm.groupedResults.map { (title, list) -> "$title ${list.size}" },
                    selectedIndex = vm.selectedTab,
                    onSelect = { i -> scope.launch { subPagerState.animateScrollToPage(i) } },
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 12.dp),
                )
                // 状态行：搜索中报已找到条数，搜完变汇总（0.2.1 格式）
                SearchStatusLine(vm)
                // 卡片入场记账：已入场过的 url 不重播（滚动回收/切分段/筛选重现都不播），
                // 新搜索代际变化时清空；同批到达的卡片按序号错开入场
                val seenUrls = remember(vm.searchGen) { mutableSetOf<String>() }
                val enterStagger = remember(vm.searchGen) { EnterStagger() }
                when {
                    // 搜索中列表还空：只靠进度条与状态行，不显示空态文案
                    vm.loading && vm.results.isEmpty() -> {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth())
                    }
                    // 搜索中当前类还没结果：不提前报空，等全部检索完再说
                    vm.loading && vm.currentTabResults.isEmpty() -> {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth())
                    }
                    vm.results.isEmpty() -> {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 24.dp),
                            ) {
                                Text(
                                    "没有搜到相关资源，换个关键词试试",
                                    color = MiuixTheme.colorScheme.secondary,
                                    fontSize = 14.sp,
                                )
                                // 零规则时搜不到是正常的：给进商店的入口
                                if (vm.rulesLoaded && vm.rules.isEmpty()) {
                                    Text(
                                        text = "暂无规则，去规则商店安装后就能搜了",
                                        color = MiuixTheme.colorScheme.secondary,
                                        fontSize = 14.sp,
                                        modifier = Modifier.padding(top = 8.dp),
                                    )
                                    Box(
                                        modifier = Modifier.padding(top = 16.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(MiuixTheme.colorScheme.primary)
                                            .clickable { vm.requestOpenStore() }
                                            .padding(horizontal = 20.dp, vertical = 10.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "去规则商店",
                                            color = MiuixTheme.colorScheme.onPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        HorizontalPager(
                            state = subPagerState,
                            beyondViewportPageCount = 1,
                            userScrollEnabled = !vm.selectionMode,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        ) { page ->
                            val pageResults = vm.tabResultsCached[page]
                            val isCurrentPage = page == vm.selectedTab
                            if (pageResults.isEmpty()) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (filterActive) "没有符合条件的结果" else "这一类没有结果",
                                        color = MiuixTheme.colorScheme.secondary,
                                        fontSize = 14.sp,
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp + LocalFloatingBarInset.current),
                                    verticalArrangement = Arrangement.spacedBy(if (hyper) 10.dp else 8.dp),
                                ) {
                                    val columns = if (landscape) 2 else 1
                                    items(
                                        pageResults.chunked(columns),
                                        key = { it.first().url },
                                    ) { chunk ->
                                      Row(
                                          horizontalArrangement = Arrangement.spacedBy(10.dp),
                                      ) {
                                        chunk.forEach { r ->
                                          Box(modifier = Modifier.weight(1f)) {
                                        val enterDelay = remember {
                                            if (!isCurrentPage || r.url in seenUrls) -1 else enterStagger.nextDelay()
                                        }
                                        var shown by remember { mutableStateOf(enterDelay < 0) }
                                        LaunchedEffect(Unit) {
                                            seenUrls.add(r.url)
                                            shown = true
                                        }
                                        val enterProgress by animateFloatAsState(
                                            targetValue = if (shown) 1f else 0f,
                                            animationSpec = tween(
                                                durationMillis = 280,
                                                delayMillis = maxOf(enterDelay, 0),
                                                easing = FastOutSlowInEasing,
                                            ),
                                            label = "card_enter",
                                        )
                                        val enterOffsetPx = with(LocalDensity.current) { 28.dp.toPx() }
                                        ResultRow(
                                            r = r,
                                            keyword = keyword,
                                            modifier = Modifier
                                                // 相关性增量排序的位移靠 animateItem 平滑；
                                                // 只挂当前页，预载页不建动画对象防双页抢帧。
                                                // 旧改法搜完才启用，与一次排序同帧冲突，
                                                // 整列上移（2026-12-19 用户实证）。
                                                .then(
                                                    if (!isCurrentPage) Modifier else Modifier.animateItem(
                                                        placementSpec = tween(220, easing = FastOutSlowInEasing),
                                                        fadeInSpec = null,
                                                        fadeOutSpec = tween(150),
                                                    )
                                                )
                                                .graphicsLayer {
                                                    alpha = enterProgress
                                                    translationY = (1f - enterProgress) * enterOffsetPx
                                                },
                                            selectionMode = vm.selectionMode,
                                            selected = r.url in vm.selectedUrls,
                                            linkState = vm.linkStatus[r.url],
                                            onClick = remember(r.url, vm.selectionMode) {
                                                {
                                                    if (vm.selectionMode) vm.toggleSelect(r.url)
                                                    else onResultClick(r)
                                                }
                                            },
                                            onLongClick = remember(r.url, vm.selectionMode) {
                                                {
                                                    if (!vm.selectionMode) {
                                                        vm.toggleSelectionMode()
                                                        vm.toggleSelect(r.url)
                                                    }
                                                }
                                            },
                                        )
                                          }
                                        }
                                        if (chunk.size < columns) {
                                            Spacer(modifier = Modifier.weight(1f))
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
        // 多选模式底部操作条：复制所选 / 分享（悬浮时借用胶囊，不再叠一层被压住）
        if (vm.selectionMode && !floating) {
            SelectionBar(vm = vm)
        }
    }

    // 进度条悬浮在搜索框下方空隙，不占布局：搜完淡出不推挤结果上移
    SearchProgressBar(vm, modifier = Modifier.align(Alignment.TopCenter).padding(top = 61.dp))
    }

    // 筛选 bottom sheet：排序 + 网盘品牌 + 仅看有效链接
    if (showFilterSheet) {
        FilterSheet(vm = vm, onDismiss = { showFilterSheet = false })
    }
}

/** 搜索进度条：3dp，轨道灰、填充 primary 按已完成规则比例，搜完淡出收起。 */
@Composable
private fun SearchProgressBar(vm: SearchViewModel, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = vm.loading,
        modifier = modifier,
        enter = fadeIn(tween(200)),
        exit = fadeOut(tween(300)),
    ) {
        val fraction by animateFloatAsState(
            targetValue = if (vm.searchTotalRules > 0) {
                vm.searchDoneRules.toFloat() / vm.searchTotalRules
            } else {
                0f
            },
            animationSpec = tween(450, easing = FastOutSlowInEasing),
            label = "search_progress",
        )
        val dark = LocalIsDark.current
        val track = when {
            LocalUiStyle.current == UiStyle.HYPER ->
                if (dark) Color(0xFF2A2A2D) else Color(0xFFE9E9EC)
            dark -> Color(0xFF3F3F3F)
            else -> Color(0xFFE4E6EA)
        }
        Box(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(50))
                .background(track),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(MiuixTheme.colorScheme.primary),
            )
        }
    }
}

/**
 * 状态行：搜索中「正在搜索 · 已找到 N 条」（省略号逐个出现），
 * 搜完「共 N 条 · M 个来源 · 用时 X.X 秒」。两套样式同文案，
 * Miuix 用 SmallTitle，经典用次级色小字。（0.2.1 原格式）
 */
@Composable
private fun SearchStatusLine(vm: SearchViewModel) {
    var dots by remember { mutableIntStateOf(0) }
    LaunchedEffect(vm.loading) {
        if (vm.loading) {
            dots = 0
            while (true) {
                delay(400)
                dots = (dots + 1) % 4
            }
        }
    }
    val text = when {
        vm.loading -> "正在搜索 · 已找到 ${vm.results.size} 条" + "·".repeat(dots)
        vm.searchTotalRules > 0 -> {
            val sources = vm.results.map { it.source }.distinct().size
            val elapsed = String.format(Locale.US, "%.1f", vm.searchElapsedSec)
            "共 ${vm.results.size} 条 · $sources 个来源 · 用时 $elapsed 秒"
        }
        else -> return
    }
    if (LocalUiStyle.current == UiStyle.HYPER) {
        SmallTitle(
            text = text,
            insideMargin = PaddingValues(start = 20.dp, top = 12.dp, bottom = 2.dp),
        )
    } else {
        Text(
            text = text,
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.secondary,
            modifier = Modifier.padding(start = 20.dp, end = 16.dp, top = 10.dp, bottom = 2.dp),
        )
    }
}

/** 多选模式底部操作条：复制所选 / 分享。 */
@Composable
private fun SelectionBar(vm: SearchViewModel) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val count = vm.selectedUrls.size

    fun copySelected() {
        val text = vm.selectedResults().joinToString("\n") { it.url }
        clipboard.setText(AnnotatedString(text))
        Toast.makeText(context, "复制成功", Toast.LENGTH_SHORT).show()
    }

    fun shareSelected() {
        val text = vm.selectedResults().joinToString("\n\n") { "${it.title}\n${it.url}" }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "分享链接"))
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            onClick = ::copySelected,
            enabled = count > 0,
            modifier = Modifier.weight(1f),
        ) {
            Text("复制所选($count)")
        }
        Button(
            onClick = ::shareSelected,
            enabled = count > 0,
            modifier = Modifier.weight(1f),
        ) {
            Text("分享")
        }
    }
}


/**
 * 卡片入场错开计时：120ms 内连续首次出现的卡片算同一批，
 * 延迟 = 批内序号 × 70ms，封顶 560ms；隔得久的新批次从 0 重新算。
 */
private class EnterStagger {
    private var lastMs = 0L
    private var countInBatch = 0

    fun nextDelay(): Int {
        val now = SystemClock.uptimeMillis()
        if (now - lastMs > 120L) countInBatch = 0
        lastMs = now
        val delay = minOf(countInBatch * 35, 210)
        countInBatch++
        return delay
    }
}
