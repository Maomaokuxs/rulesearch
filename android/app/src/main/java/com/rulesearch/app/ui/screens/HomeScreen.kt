package com.rulesearch.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rulesearch.app.ui.ChristmasTitle
import com.rulesearch.app.SearchViewModel
import com.rulesearch.app.UiStyle
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 首页：经典搜索框居中、历史在下方；澎湃标题与历史在上方，搜索框沉底锚定在底部导航上方（拇指区）。点搜索框进独立搜索页。 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun HomeView(
    vm: SearchViewModel,
    onSearchBoxClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedContentScope,
) {
    fun go(kw: String) {
        vm.keyword = kw
        vm.search()
    }

    val hyper = LocalUiStyle.current == UiStyle.HYPER
    val landscape = LocalLandscape.current
    if (landscape) {
        // 横屏分割：左搜索（标题+搜索框不全宽），右历史
        Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.weight(1.1f).fillMaxSize()
                    .padding(start = 24.dp, end = 16.dp, top = 24.dp),
            ) {
                if (hyper) {
                    ChristmasTitle(
                        text = "搜索",
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                } else {
                    Text(
                        text = "RuleSearch",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 38.sp,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                }
                SearchBoxStatic(
                    displayText = "",
                    onClick = onSearchBoxClick,
                    boxH = 56.dp,
                    showSearchButton = true,
                    shadow = hyper,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                )
                if (vm.rulesLoaded && vm.rules.isEmpty()) {
                    Text(
                        text = "暂无规则，去规则商店安装后就能搜了",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.secondary,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                    Box(
                        modifier = Modifier.padding(top = 12.dp)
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
            Column(
                modifier = Modifier.weight(1f).fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = 24.dp, bottom = 24.dp, end = 8.dp),
            ) {
                if (vm.homeHistoryVisible && vm.history.isNotEmpty()) {
                    var histEdit by remember { mutableStateOf(false) }
                    BackHandler(enabled = com.rulesearch.app.ui.LocalPageActive.current && histEdit) { histEdit = false }
                    SmallTitle(
                        text = "历史搜索",
                        insideMargin = PaddingValues(start = 20.dp, top = 8.dp, bottom = 4.dp),
                    )
                    HistoryFlow(
                        history = vm.history,
                        editMode = histEdit,
                        onEnterEdit = { histEdit = true },
                        onExitEdit = { histEdit = false },
                        onSearch = { go(it) },
                        onDelete = { vm.deleteHistoryItem(it) },
                    )
                }
            }
        }
    } else if (hyper) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Miuix：自绘标题，位置与二级页标题对齐（经典解决方案，不用 TopAppBar 大标题）
            ChristmasTitle(
                text = "搜索",
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 24.dp, end = 20.dp, top = if (LocalLandscape.current) 24.dp else 64.dp, bottom = 16.dp),
            )
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(top = 8.dp, bottom = 104.dp + LocalFloatingBarInset.current),
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.Top,
                ) {
                    // 历史搜索
                    if (vm.homeHistoryVisible && vm.history.isNotEmpty()) {
                        var histEdit by remember { mutableStateOf(false) }
                        BackHandler(enabled = com.rulesearch.app.ui.LocalPageActive.current && histEdit) { histEdit = false }
                        SmallTitle(
                            text = "历史搜索",
                            insideMargin = PaddingValues(start = 20.dp, top = 8.dp, bottom = 4.dp),
                        )
                        HistoryFlow(
                            history = vm.history,
                            editMode = histEdit,
                            onEnterEdit = { histEdit = true },
                            onExitEdit = { histEdit = false },
                            onSearch = { go(it) },
                            onDelete = { vm.deleteHistoryItem(it) },
                        )
                    }
                }
                // 底部锚定：零规则提示（有的话）在上，搜索框在下，悬浮胶囊栏上方留 20dp
                Column(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, bottom = maxOf(LocalFloatingBarInset.current, 16.dp)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (vm.rulesLoaded && vm.rules.isEmpty()) {
                        Text(
                            text = "暂无规则，去规则商店安装后就能搜了",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.secondary,
                        )
                        Box(
                            modifier = Modifier.padding(top = 12.dp)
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
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                    // 静态搜索框：只做展示，点开独立搜索页
                    SearchBoxStatic(
                        displayText = "",
                        onClick = onSearchBoxClick,
                        boxH = 56.dp,
                        showSearchButton = true,
                        shadow = true,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                    )
                }
            }
        }
    } else {
        // 经典：原始布局，搜索框居中，下方历史 chips，零规则提示跟在历史下方
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 220.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top,
        ) {
            Text(
                text = "RuleSearch",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 38.sp,
            )
            // 静态搜索框：只做展示，点开独立搜索页（下拉已删，不再被盖）
            SearchBoxStatic(
                displayText = "",
                onClick = onSearchBoxClick,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp),
                boxH = 56.dp,
                showSearchButton = true,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
            )
            // 历史搜索：下拉已删，胶囊不再被盖
            if (vm.homeHistoryVisible && vm.history.isNotEmpty()) {
                var histEdit by remember { mutableStateOf(false) }
                BackHandler(enabled = com.rulesearch.app.ui.LocalPageActive.current && histEdit) { histEdit = false }
                HistoryFlow(
                    history = vm.history,
                    editMode = histEdit,
                    onEnterEdit = { histEdit = true },
                    onExitEdit = { histEdit = false },
                    onSearch = { go(it) },
                    onDelete = { vm.deleteHistoryItem(it) },
                )
            }
            // 零规则提示放页面底部，不占历史搜索的位置
            if (vm.rulesLoaded && vm.rules.isEmpty()) {
                Text(
                    text = "暂无规则，去规则商店安装后就能搜了",
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 24.dp, start = 20.dp, end = 20.dp),
                )
                Box(
                    modifier = Modifier.padding(top = 12.dp)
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


/** 历史记录多行胶囊：长按进入编辑模式，右上角叉删除。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryFlow(
    history: List<String>,
    editMode: Boolean,
    onEnterEdit: () -> Unit,
    onExitEdit: () -> Unit,
    onSearch: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = 20.dp, start = 20.dp, end = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        history.forEach { h ->
            // 外层不裁剪：给右上角删除角标留探出量（上/右各 6dp），
            // 角标半探出胶囊边缘，流式间距 8dp 内不压相邻胶囊
            Box(modifier = Modifier.padding(top = 6.dp, end = 6.dp)) {
                Box(
                    modifier = Modifier.clip(CircleShape)
                        .background(cardBackground())
                        // 澎湃：胶囊加 1.5dp 描边，质感加厚
                        .then(
                            if (LocalUiStyle.current == UiStyle.HYPER) {
                                Modifier.border(1.5.dp, MiuixTheme.colorScheme.outline, CircleShape)
                            } else {
                                Modifier
                            }
                        )
                        .combinedClickable(
                            onClick = {
                                if (editMode) onExitEdit() else onSearch(h)
                            },
                            onLongClick = { if (!editMode) onEnterEdit() },
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    // 胶囊内只剩历史词文字
                    Text(
                        text = h,
                        fontSize = 15.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // 编辑模式：× 小圆角标叠在胶囊右上角外侧，半探出边缘；
                // 热区 36dp（无障碍点按），视觉圆 20dp，error/onError 主题色深浅都分明
                if (editMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 12.dp, y = (-12).dp)
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable { onDelete(h) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(MiuixTheme.colorScheme.error),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "×",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.onError,
                            )
                        }
                    }
                }
            }
        }
    }
}
