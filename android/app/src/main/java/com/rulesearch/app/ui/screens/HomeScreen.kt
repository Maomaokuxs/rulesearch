package com.rulesearch.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rulesearch.app.SearchViewModel
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 首页：标题与历史在上方，搜索框沉底锚定在底部导航上方（拇指区）。点搜索框进独立搜索页。 */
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

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(top = 220.dp, bottom = 104.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top,
        ) {
            Text(
                text = "RuleSearch",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 38.sp,
            )
            // 历史搜索
            if (vm.history.isNotEmpty()) {
                var histEdit by remember { mutableStateOf(false) }
                BackHandler(enabled = histEdit) { histEdit = false }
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
        // 底部锚定：零规则提示（有的话）在上，搜索框在下，距底 16dp
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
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
            Box(
                modifier = Modifier.clip(CircleShape)
                    .background(cardBackground())
                    .combinedClickable(
                        onClick = {
                            if (editMode) onExitEdit() else onSearch(h)
                        },
                        onLongClick = { if (!editMode) onEnterEdit() },
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = h,
                    fontSize = 15.sp,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // 编辑模式：右上角删除叉
                if (editMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 10.dp, y = (-10).dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(MiuixTheme.colorScheme.error)
                            .clickable { onDelete(h) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "×",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onError,
                        )
                    }
                }
            }
        }
    }
}
