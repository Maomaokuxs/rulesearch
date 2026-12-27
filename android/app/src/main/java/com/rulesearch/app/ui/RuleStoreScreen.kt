package com.rulesearch.app.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rulesearch.app.SearchViewModel
import com.rulesearch.app.UiStyle
import com.rulesearch.app.StoreRule
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Download
import top.yukonga.miuix.kmp.icon.extended.SelectAll
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 规则商店页：拉清单看全部规则，单条安装/更新，右上角 + 号批量导入。 */
@Composable
fun RuleStoreScreen(vm: SearchViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<StoreRule>?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    // 商店网络/安装错误只在页面内显示，不弹底部气泡（2026-12-19 用户定）
    var pageError by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf("all") } // all | pan | magnet
    var multiSelect by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var installing by remember { mutableStateOf<Set<String>>(emptySet()) }
    var batchInstalling by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    // Bottom action bar fade + slide, driven by state so exit animates too.
    val barAlpha by animateFloatAsState(
        targetValue = if (multiSelect) 1f else 0f,
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "storeBarAlpha",
    )
    val barOffsetY by animateFloatAsState(
        targetValue = if (multiSelect) 0f else 48f,
        animationSpec = tween(200, easing = FastOutSlowInEasing),
        label = "storeBarOffset",
    )

    fun toast(msg: String) =
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    var refreshing by remember { mutableStateOf(false) }
    suspend fun refresh() {
        if (refreshing) return
        refreshing = true
        try {
        val (list, err) = vm.fetchStore()
        if (err != null) {
            loadFailed = true
            loadError = err
        } else {
            items = list
            loadFailed = false
            loadError = null
            pageError = null
        }
        } finally {
            refreshing = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

    // Smoothly scroll back to top when the filter changes.
    LaunchedEffect(filter) {
        if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
            listState.animateScrollToItem(0)
        }
    }

    // 多选模式下系统返回先退出多选，不直接回规则管理
    BackHandler(enabled = LocalPageActive.current && multiSelect) {
        multiSelect = false
        selected = emptySet()
    }

    val all = items.orEmpty()
    val panCount = all.count { it.type != "magnet" }
    val magnetCount = all.count { it.type == "magnet" }
    val visible = when (filter) {
        "pan" -> all.filter { it.type != "magnet" }
        "magnet" -> all.filter { it.type == "magnet" }
        else -> all
    }
    // 多选时只有未安装/有更新的能选
    val selectable = visible.filter { it.status != "installed" }.map { it.name }.toSet()
    val allVisibleSelected = selectable.isNotEmpty() && selectable.all { it in selected }

    fun exitMultiSelect() {
        multiSelect = false
        selected = emptySet()
    }

    fun installOne(item: StoreRule) {
        if (item.name in installing || batchInstalling || multiSelect) return
        scope.launch {
            installing += item.name
            val (installed, failed) = vm.installStoreRules(listOf(item.name))
            installing -= item.name
            if (installed.isNotEmpty()) {
                items = items?.map {
                    if (it.name == item.name) it.copy(status = "installed", localVersion = it.version) else it
                }
            } else if (failed > 0) {
                pageError = "安装失败，请检查网络后重试"
            }
        }
    }

    fun installSelected() {
        if (selected.isEmpty() || batchInstalling) return
        scope.launch {
            batchInstalling = true
            val names = selected.toList()
            val (installed, failed) = vm.installStoreRules(names)
            batchInstalling = false
            if (installed.isNotEmpty()) {
                val done = installed.toSet()
                items = items?.map {
                    if (it.name in done) it.copy(status = "installed", localVersion = it.version) else it
                }
            }
            if (failed == 0) {
                exitMultiSelect()
                pageError = null
                toast("已安装 ${installed.size} 条规则")
            } else {
                selected = selected - installed.toSet()
                pageError = "已安装 ${installed.size} 条，$failed 条失败，请检查网络后重试"
            }
        }
    }

    val floating = true // 多选统一悬浮胶囊样式（非悬浮底栏也弹胶囊）
    // 悬浮模式：多选功能借用胶囊（全选 / 安装所选 / 退出），不再叠底部操作栏
    RegisterCapsuleSelection(
        active = multiSelect,
        selection = CapsuleSelection(
            signature = "store:${selected.hashCode()}:${selected.size}:$allVisibleSelected:$batchInstalling",
            countText = "已选 ${selected.size}",
            actions = listOf(
                CapsuleAction(
                    label = if (allVisibleSelected) "取消全选" else "全选",
                    icon = MiuixIcons.SelectAll,
                ) {
                    selected = if (allVisibleSelected) selected - selectable
                    else selected + selectable
                },
                CapsuleAction(
                    label = if (batchInstalling) "安装中…" else "安装",
                    icon = MiuixIcons.Download,
                    enabled = selected.isNotEmpty() && !batchInstalling,
                    kind = CapsuleActionKind.PRIMARY,
                ) { installSelected() },
            ),
            onExit = { exitMultiSelect() },
        ),
    )

    val landscapeStore = LocalLandscape.current
    Column(modifier = Modifier.fillMaxSize()) {
        if (landscapeStore && !multiSelect) {
            // 横屏：标题/分类/镜像源合并一行，腾空间给列表
            Row(
                modifier = Modifier.fillMaxWidth()
                    .padding(start = 24.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "规则商店",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 28.sp,
                )
                StoreFilterChip("全部", all.size, selected = filter == "all") { filter = "all"; selected = emptySet() }
                StoreFilterChip("网盘", panCount, selected = filter == "pan") { filter = "pan"; selected = emptySet() }
                StoreFilterChip("磁力", magnetCount, selected = filter == "magnet") { filter = "magnet"; selected = emptySet() }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "镜像源",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Switch(
                    checked = vm.mirrorSourceEnabled,
                    onCheckedChange = { vm.updateMirrorSource(it) },
                )
                Box(
                    modifier = Modifier.size(40.dp)
                        .clip(CircleShape)
                        .background(MiuixTheme.colorScheme.secondaryContainer)
                        .clickable { multiSelect = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "+",
                        fontSize = 20.sp,
                        color = MiuixTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
            if (pageError != null) {
                Text(
                    text = pageError!!,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 24.dp, end = 16.dp, bottom = 4.dp),
                )
            }
        } else {
        // 标题行：规则商店 / 已选 N 条 + 右上角 + / ✕
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(start = 24.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (multiSelect) "已选 ${selected.size} 条" else "规则商店",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 32.sp,
            )
            if (!(multiSelect && floating)) Box(
                modifier = Modifier.size(40.dp)
                    .clip(CircleShape)
                    .background(MiuixTheme.colorScheme.secondaryContainer)
                    .clickable {
                        if (multiSelect) exitMultiSelect() else multiSelect = true
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (multiSelect) "✕" else "+",
                    fontSize = 20.sp,
                    color = MiuixTheme.colorScheme.onSecondaryContainer,
                )
            }
        }

        if (!multiSelect) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clickable { vm.updateMirrorSource(!vm.mirrorSourceEnabled) }
                    .padding(start = 24.dp, end = 16.dp, top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "规则镜像源",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = when {
                            !vm.mirrorSourceEnabled -> "已关闭，只走 GitHub 主源"
                            vm.storeSource.isNotBlank() -> "当前源：${vm.storeSource}"
                            else -> "主源连不上时自动切换镜像"
                        },
                        fontSize = 12.sp,
                        color = MiuixTheme.colorScheme.secondary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Switch(
                    checked = vm.mirrorSourceEnabled,
                    onCheckedChange = { vm.updateMirrorSource(it) },
                )
            }
            if (pageError != null) {
                Text(
                    text = pageError!!,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 24.dp, end = 16.dp, top = 8.dp),
                )
            }
        }

        // 筛选 chips：全部 / 网盘 / 磁力（带数量）
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StoreFilterChip("全部", all.size, selected = filter == "all") { filter = "all"; selected = emptySet() }
            StoreFilterChip("网盘", panCount, selected = filter == "pan") { filter = "pan"; selected = emptySet() }
            StoreFilterChip("磁力", magnetCount, selected = filter == "magnet") { filter = "magnet"; selected = emptySet() }
        }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                items == null -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        if (loadFailed) {
                            Text(
                                text = loadError ?: "清单拉取失败",
                                fontSize = 15.sp,
                                color = MiuixTheme.colorScheme.secondary,
                            )
                            Box(
                                modifier = Modifier.padding(top = 16.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MiuixTheme.colorScheme.primary)
                                    .clickable { scope.launch { refresh() } }
                                    .padding(horizontal = 20.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(text = "重新加载", color = MiuixTheme.colorScheme.onPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            CircularProgressIndicator()
                            Text(
                                text = "加载中…",
                                fontSize = 14.sp,
                                color = MiuixTheme.colorScheme.secondary,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        }
                    }
                }
                visible.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "没有符合条件的规则",
                            fontSize = 15.sp,
                            color = MiuixTheme.colorScheme.secondary,
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 4.dp,
                            bottom = (if (multiSelect && !floating) 96.dp else 24.dp) + LocalFloatingBarInset.current,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val columns = if (landscapeStore) 2 else 1
                        items(
                            visible.chunked(columns),
                            key = { it.first().name + "|" + it.first().file },
                        ) { chunk ->
                          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            chunk.forEach { item ->
                            Box(modifier = Modifier.weight(1f)) {
                            StoreRuleCard(
                                modifier = Modifier
                                    .animateItem(
                                        placementSpec = tween(220, easing = FastOutSlowInEasing),
                                        fadeInSpec = tween(180, easing = FastOutSlowInEasing),
                                        fadeOutSpec = tween(150),
                                    ),
                                item = item,
                                multiSelect = multiSelect,
                                checked = item.name in selected,
                                installing = item.name in installing,
                                onToggleSelect = {
                                    if (item.status != "installed") {
                                        selected = if (item.name in selected) selected - item.name
                                        else selected + item.name
                                    }
                                },
                                onInstall = { installOne(item) },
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

            // 底部悬浮操作栏（多选模式；悬浮胶囊模式借用胶囊，不再叠一层）
            if (!floating && (multiSelect || barAlpha > 0.01f)) {
                Row(
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = barAlpha
                            translationY = barOffsetY
                        }
                        .padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 12.dp + LocalFloatingBarInset.current)
                        .then(if (LocalGlass.current.active) Modifier else Modifier.shadow(elevation = 10.dp, shape = glassCardShape(16.dp)))
                        .glassSurface(glassCardShape(16.dp), cardBackground())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (allVisibleSelected) "取消全选" else "全选",
                        fontSize = 15.sp,
                        fontWeight = if (LocalUiStyle.current == UiStyle.HYPER) FontWeight.Bold else FontWeight.Medium,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp))
                            .clickable {
                                selected = if (allVisibleSelected) selected - selectable
                                else selected + selectable
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected.isEmpty() || batchInstalling) MiuixTheme.colorScheme.outline
                                else MiuixTheme.colorScheme.primary,
                            )
                            .clickable(enabled = selected.isNotEmpty() && !batchInstalling) {
                                installSelected()
                            }
                            .padding(
                            horizontal = if (LocalUiStyle.current == UiStyle.HYPER) 24.dp else 20.dp,
                            vertical = if (LocalUiStyle.current == UiStyle.HYPER) 12.dp else 10.dp,
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (batchInstalling) "安装中…" else "安装所选（${selected.size}）",
                            // 未选/安装中是禁用态灰底，文字须 onSurface，
                            // 不能灰底配 onPrimary（深色黑字压深灰看不清）
                            color = if (selected.isEmpty() || batchInstalling) {
                                MiuixTheme.colorScheme.onSurface
                            } else {
                                MiuixTheme.colorScheme.onPrimary
                            },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

/** 筛选 chip：选中蓝底白字，未选中卡片底。 */
@Composable
private fun StoreFilterChip(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(50.dp))
            .background(
                if (selected) MiuixTheme.colorScheme.primary else cardBackground(),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "$label $count",
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
        )
    }
}

/** 商店里的一条规则卡：名 + 类型徽章 + 版本，右侧安装按钮或多选复选框。 */
@Composable
private fun StoreRuleCard(
    modifier: Modifier = Modifier,
    item: StoreRule,
    multiSelect: Boolean,
    checked: Boolean,
    installing: Boolean,
    onToggleSelect: () -> Unit,
    onInstall: () -> Unit,
) {
    val installed = item.status == "installed"
    Row(
        modifier = modifier.fillMaxWidth()
            .clip(glassCardShape(16.dp))
            .background(cardBackground())
            .glassEdge(glassCardShape(16.dp))
            .then(
                if (multiSelect && !installed) Modifier.clickable { onToggleSelect() }
                else Modifier,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = item.name,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.padding(top = 6.dp)
                        .background(
                            if (item.type == "magnet") Color(0xFF8B5CF6) else MiuixTheme.colorScheme.primary,
                            RoundedCornerShape(6.dp),
                        )
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = if (item.type == "magnet") "磁力" else "网盘",
                        fontSize = 11.sp,
                        color = if (item.type == "magnet") Color.White else MiuixTheme.colorScheme.onPrimary,
                    )
                }
                Text(
                    text = when {
                        item.status == "update" -> "v${item.localVersion.ifBlank { "?" }} → v${item.version}"
                        item.version.isNotBlank() -> "v${item.version}"
                        else -> ""
                    },
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.secondary,
                    modifier = Modifier.padding(start = 8.dp, top = 6.dp),
                )
            }
        }
        if (multiSelect) {
            // 复选框放在原安装按钮的位置；已安装的灰色带勾、不可选
            Box(
                modifier = Modifier.size(24.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            installed -> MiuixTheme.colorScheme.outline
                            checked -> MiuixTheme.colorScheme.primary
                            else -> Color.Transparent
                        },
                    )
                    .border(
                        1.5.dp,
                        when {
                            installed -> MiuixTheme.colorScheme.outline
                            checked -> MiuixTheme.colorScheme.primary
                            else -> MiuixTheme.colorScheme.secondary
                        },
                        CircleShape,
                    )
                    .then(
                        if (!installed) Modifier.clickable { onToggleSelect() }
                        else Modifier,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (installed || checked) {
                    Text(
                        text = "✓",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (installed) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onPrimary,
                    )
                }
            }
        } else {
            // 状态按钮：未安装/有更新蓝色，已安装灰色
            Box(
                modifier = Modifier.padding(start = 12.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (installed) MiuixTheme.colorScheme.outline
                        else MiuixTheme.colorScheme.primary,
                    )
                    .then(
                        if (!installed && !installing) Modifier.clickable { onInstall() }
                        else Modifier,
                    )
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = when {
                        installing -> "安装中…"
                        installed -> "已安装"
                        item.status == "update" -> "更新"
                        else -> "安装"
                    },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (installed) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onPrimary,
                )
            }
        }
    }
}
