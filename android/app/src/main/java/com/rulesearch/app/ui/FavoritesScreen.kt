package com.rulesearch.app.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.runtime.remember
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.rulesearch.app.FavoriteUi
import com.rulesearch.app.SearchResultUi
import com.rulesearch.app.SearchViewModel
import com.rulesearch.app.UiStyle
import com.rulesearch.app.ui.components.PredictiveBackPage
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.FavoritesFill
import top.yukonga.miuix.kmp.icon.extended.ListView
import top.yukonga.miuix.kmp.icon.extended.Play
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.SelectAll
import top.yukonga.miuix.kmp.icon.extended.Share
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 收藏页（底部 dock 的"收藏"标签）。长按条目进入多选：全选 / 复制 / 分享 / 删除所选。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FavoritesTab(vm: SearchViewModel, browsePage: Boolean? = null) {
    // browsePage: null=收藏页内切换形态（认 vm.browseMode + 三角菜单）；
    // true=独立浏览页；false=独立形态下的纯收藏页（两者都无三角）
    var opened by remember { mutableStateOf<FavoriteUi?>(null) }
    var openedBrowse by remember { mutableStateOf<SearchResultUi?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    // 三角顺时针累积旋转：每次点击 +180°，一直转圈不回摆（2026-12-28 用户定）
    var triangleTarget by remember { mutableFloatStateOf(90f) }
    var menuSpinTarget by remember { mutableFloatStateOf(0f) }
    var switchClickStreak by remember { mutableIntStateOf(0) }
    var lastSwitchClick by remember { mutableLongStateOf(0L) }
    // 菜单收回（点任意位置/选菜单项/返回）三角顺时针转回倒三角（朝下），
    // 不只点三角关闭时才回位（2026-12-28 用户反馈收回不回倒三角）
    fun closeMenu() {
        if (!menuOpen) return
        menuOpen = false
        val mod = ((triangleTarget % 360f) + 360f) % 360f
        if (mod != 90f) triangleTarget += 180f
    }
    val hyper = LocalUiStyle.current == UiStyle.HYPER
    val isBrowse = browsePage ?: vm.browseMode
    LaunchedEffect(isBrowse) { if (isBrowse) vm.ensureBrowseLoaded() }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    // 长按多选
    var multiSelect by remember { mutableStateOf(false) }
    var selectedUrls by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    fun exitMultiSelect() {
        multiSelect = false
        selectedUrls = emptySet()
    }

    // 多选模式下系统返回先退出多选，不直接回上一级
    BackHandler(enabled = LocalPageActive.current && multiSelect) { exitMultiSelect() }

    // 收藏/浏览菜单开时返回先关菜单，不切页（2026-12-27 预测性返回适配）
    BackHandler(enabled = LocalPageActive.current && menuOpen) { closeMenu() }

    // 切到其他标签页（或切独立形态）时下拉自动收回：三页全保活，
    // 不收回的话切回来菜单还开着（2026-12-29 用户反馈）
    val pageActive = LocalPageActive.current
    LaunchedEffect(pageActive, browsePage, menuOpen) {
        if ((!pageActive || browsePage != null) && menuOpen) {
            closeMenu()
            switchClickStreak = 0
        }
    }

    val allUrls = vm.favorites.map { it.url }.toSet()
    val allSelected = allUrls.isNotEmpty() && allUrls.all { it in selectedUrls }
    val selectedFavorites = vm.favorites.filter { it.url in selectedUrls }

    fun toggleAll() {
        selectedUrls = if (allSelected) emptySet() else allUrls
    }

    fun copySelected() {
        val text = selectedFavorites.joinToString("\n") { it.url }
        clipboard.setText(AnnotatedString(text))
        Toast.makeText(context, "复制成功", Toast.LENGTH_SHORT).show()
    }

    fun shareSelected() {
        val text = selectedFavorites.joinToString("\n\n") { "${it.title}\n${it.url}" }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "分享链接"))
    }

    val floating = true // 多选统一悬浮胶囊样式（非悬浮底栏也弹胶囊）
    // 悬浮模式：多选功能借用胶囊（全选 / 复制 / 分享 / 删除 / 退出），不再叠底部操作栏
    RegisterCapsuleSelection(
        active = multiSelect,
        selection = CapsuleSelection(
            signature = "favorites:${selectedUrls.hashCode()}:${selectedUrls.size}:$allSelected",
            countText = "已选 ${selectedUrls.size}",
            actions = listOf(
                CapsuleAction(
                    label = if (allSelected) "取消全选" else "全选",
                    icon = MiuixIcons.SelectAll,
                ) { toggleAll() },
                CapsuleAction(
                    label = "复制",
                    icon = MiuixIcons.Copy,
                    enabled = selectedUrls.isNotEmpty(),
                ) { copySelected() },
                CapsuleAction(
                    label = "分享",
                    icon = MiuixIcons.Share,
                    enabled = selectedUrls.isNotEmpty(),
                ) { shareSelected() },
                CapsuleAction(
                    label = "删除",
                    icon = MiuixIcons.Delete,
                    enabled = selectedUrls.isNotEmpty(),
                    kind = CapsuleActionKind.DANGER,
                ) { showDeleteConfirm = true },
            ),
            onExit = { exitMultiSelect() },
        ),
    )

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier.fillMaxSize(),
    ) {
        // 标题行：多选且非悬浮时显示已选数量 + ✕（悬浮时胶囊已显示，不重复）
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(start = 24.dp, end = 20.dp, top = if (LocalLandscape.current) 24.dp else 64.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChristmasTitle(
                    text = if (multiSelect && !floating) {
                        "已选 ${selectedUrls.size} 项"
                    } else if (isBrowse) {
                        "浏览"
                    } else {
                        "收藏"
                    },
                    color = MiuixTheme.colorScheme.onSurface,
                    showHat = !(multiSelect && !floating),
                )
                if (!multiSelect && browsePage == null) {
                    val triangleRotation by animateFloatAsState(
                        targetValue = triangleTarget,
                        animationSpec = tween(durationMillis = 220),
                        label = "browseSwitchTriangleRotation",
                    )
                    val triangleTint by animateColorAsState(
                        targetValue = if (menuOpen) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.secondary
                        },
                        animationSpec = tween(durationMillis = 180),
                        label = "browseSwitchTriangleTint",
                    )
                    // 标题旁小胶囊圆点菜单钮：切换收藏/浏览。固定尺寸、
                    // 开/关同形同位不跳动（旧下拉箭头字形丑且点击移位，
                    // 2026-12-27 用户反馈）；点任意位置关菜单见下方覆盖层。
                    // 实心三角指示器：固定尺寸胶囊内居中，开菜单时翻转朝上，
                    // 位置不跳（2026-12-27 用户定）
                    Box(
                        modifier = Modifier.padding(start = 10.dp)
                            .width(46.dp).height(28.dp)
                            .clip(CircleShape)
                            .background(
                                if (menuOpen) {
                                    MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                } else {
                                    switchCapsuleGray()
                                },
                            )
                            .clickable {
                                triangleTarget += 180f
                                val now = System.currentTimeMillis()
                                switchClickStreak = if (now - lastSwitchClick < 2000L) {
                                    switchClickStreak + 1
                                } else { 1 }
                                lastSwitchClick = now
                                if (switchClickStreak >= 5) {
                                    // 一直连点：带着下拉栏一起转一圈 + 底部气泡整活
                                    switchClickStreak = 0
                                    menuOpen = true
                                    // 整活强制开菜单：三角须朝上，奇偶不对再顺时针补半圈
                                    val mod = ((triangleTarget % 360f) + 360f) % 360f
                                    if (mod != 270f) triangleTarget += 180f
                                    menuSpinTarget += 360f
                                    // 气泡用应用内既有 Toast（复制成功/已是最新版本同款），
                                    // 不用更新弹窗玻璃卡（2026-12-28 用户定）
                                    Toast.makeText(
                                        context, "看我给你整个活🌀", Toast.LENGTH_SHORT,
                                    ).show()
                                } else {
                                    menuOpen = !menuOpen
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        // Miuix 无专用实心三角/下拉箭头（ExpandMore 是全屏展开
                        // 图形），用同库 Play 实心三角旋转 90° 朝下、开菜单
                        // 朝上，与底栏等图标同源（2026-12-27 用户问来源统一）
                        Icon(
                            imageVector = MiuixIcons.Play,
                            contentDescription = "切换收藏或浏览",
                            tint = triangleTint,
                            modifier = Modifier.size(15.dp)
                                .graphicsLayer { rotationZ = triangleRotation },
                        )
                    }
                }
            }
            if (multiSelect && !floating) {
                Box(
                    modifier = Modifier.size(40.dp)
                        .clip(CircleShape)
                        .background(MiuixTheme.colorScheme.secondaryContainer)
                        .clickable { exitMultiSelect() },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "✕",
                        fontSize = 20.sp,
                        color = MiuixTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }
        if (isBrowse) {
            // 浏览形态预测性返回：手势缩放预览，松手切回收藏；
            // 独立浏览页返回归 AppRoot 回搜索页，不在此抢
            PredictiveBackPage(
                enabled = browsePage == null && !menuOpen && openedBrowse == null,
                predictive = vm.predictiveBack,
                onBack = { vm.updateBrowseMode(false); true },
                modifier = Modifier.weight(1f),
            ) {
                BrowseContent(vm = vm, onOpen = { openedBrowse = it })
            }
        } else if (vm.favorites.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "还没有收藏，在搜索结果里点「收藏」即可保存",
                    color = MiuixTheme.colorScheme.secondary,
                    fontSize = 14.sp,
                )
            }
        } else {
            val favLandscape = LocalLandscape.current
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp, top = 4.dp,
                    bottom = (if (multiSelect && !floating) 96.dp else 16.dp) +
                        LocalFloatingBarInset.current,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val columns = if (favLandscape) 2 else 1
                items(vm.favorites.chunked(columns)) { chunk ->
                  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                   chunk.forEach { f ->
                    val asResult = SearchResultUi(
                        title = f.title,
                        url = f.url,
                        size = f.size,
                        time = f.time,
                        source = f.source,
                        kind = f.kind,
                    )
                    Row(
                        modifier = Modifier.weight(1f)
                            .clip(glassCardShape(16.dp))
                            .background(cardBackground())
                            .glassEdge(glassCardShape(16.dp))
                            .combinedClickable(
                                onClick = {
                                    if (multiSelect) {
                                        selectedUrls = if (f.url in selectedUrls) {
                                            selectedUrls - f.url
                                        } else {
                                            selectedUrls + f.url
                                        }
                                    } else {
                                        opened = f
                                    }
                                },
                                onLongClick = {
                                    if (!multiSelect) {
                                        multiSelect = true
                                        selectedUrls = setOf(f.url)
                                    }
                                },
                            )
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = f.title,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.Medium,
                                fontSize = 17.sp,
                                lineHeight = 23.8.sp,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Box(modifier = Modifier.padding(top = 6.dp)) {
                                ResultMetaLine(asResult)
                            }
                        }
                        if (multiSelect) {
                            // 多选勾选圈占星标同样的 36dp 位置，条目不跳动
                            Box(
                                modifier = Modifier.size(36.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                SelectCircle(selected = f.url in selectedUrls)
                            }
                        } else {
                            // 右侧蓝色星标：点按取消收藏
                            Box(
                                modifier = Modifier.size(36.dp).clip(CircleShape)
                                    .clickable { vm.removeFavorite(f.url) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "★",
                                    fontSize = 20.sp,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                   }
                   if (chunk.size < columns) Box(modifier = Modifier.weight(1f))
                  }
                }
            }
        }
    }

        // 底部宽悬浮操作栏（经典/贴底多选模式，与规则管理一致；悬浮胶囊模式借用胶囊）
        if (multiSelect && !floating) {
            Row(
                modifier = Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 12.dp + LocalFloatingBarInset.current)
                    .then(if (LocalGlass.current.active) Modifier else Modifier.shadow(elevation = 10.dp, shape = glassCardShape(16.dp)))
                    .glassSurface(glassCardShape(16.dp), cardBackground())
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 四个功能放不下文字：纯图标，点按区 44dp，删除红色区分
                val actionIcon: @Composable (ImageVector, String, Boolean, Boolean, () -> Unit) -> Unit =
                    { icon, label, enabled, danger, onClick ->
                        Box(
                            modifier = Modifier.weight(1f).size(44.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        !enabled -> MiuixTheme.colorScheme.outline.copy(alpha = 0.5f)
                                        danger -> Color(0xFFE5484D)
                                        else -> MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                                    },
                                )
                                .clickable(enabled = enabled) { onClick() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = label,
                                tint = if (danger) MiuixTheme.colorScheme.onPrimary
                                    else MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                actionIcon(
                    MiuixIcons.SelectAll,
                    if (allSelected) "取消全选" else "全选",
                    true, false,
                ) { toggleAll() }
                actionIcon(MiuixIcons.Copy, "复制", selectedUrls.isNotEmpty(), false) { copySelected() }
                actionIcon(MiuixIcons.Share, "分享", selectedUrls.isNotEmpty(), false) { shareSelected() }
                actionIcon(MiuixIcons.Delete, "删除", selectedUrls.isNotEmpty(), true) {
                    showDeleteConfirm = true
                }
            }
        }
    }

    // 收藏/浏览下拉菜单：点任意位置退出不切换，点菜单项切换；
    // 弹出/收起带缩放淡入动画，锚点在标题三角下方（2026-12-28 用户要）
    val menuSpin by animateFloatAsState(
        targetValue = menuSpinTarget,
        animationSpec = tween(durationMillis = 700),
        label = "browseSwitchMenuSpin",
    )
    AnimatedVisibility(
        visible = menuOpen && browsePage == null && LocalPageActive.current,
        enter = fadeIn(animationSpec = tween(durationMillis = 160)) +
            scaleIn(
                initialScale = 0.88f,
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.18f, 0f),
                animationSpec = tween(durationMillis = 200),
            ),
        exit = fadeOut(animationSpec = tween(durationMillis = 130)) +
            scaleOut(
                targetScale = 0.92f,
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.18f, 0f),
                animationSpec = tween(durationMillis = 150),
            ),
    ) {
        Box(
            modifier = Modifier.fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { closeMenu() },
        ) {
            Column(
                modifier = Modifier
                    .graphicsLayer { rotationZ = menuSpin }
                    .padding(
                        start = 24.dp,
                        top = if (LocalLandscape.current) 76.dp else 116.dp,
                    )
                    .width(168.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(cardBackground())
                    .glassEdge(RoundedCornerShape(20.dp))
                    .padding(8.dp),
            ) {
                val menuItem: @Composable (Boolean, String, () -> Unit) -> Unit =
                    { selected, label, onClick ->
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (selected) {
                                        MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)
                                    } else {
                                        Color.Transparent
                                    },
                                )
                                .clickable { onClick() }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (label == "浏览") {
                                    if (hyper) MiuixIcons.ListView
                                    else Icons.AutoMirrored.Filled.List
                                } else if (hyper) {
                                    MiuixIcons.Demibold.FavoritesFill
                                } else {
                                    Icons.Filled.FavoriteBorder
                                },
                                contentDescription = label,
                                tint = if (selected) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = label,
                                fontSize = 16.sp,
                                fontWeight = if (selected) {
                                    FontWeight.Bold
                                } else {
                                    FontWeight.Medium
                                },
                                color = if (selected) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }
                menuItem(!vm.browseMode, "收藏") {
                    closeMenu()
                    vm.updateBrowseMode(false)
                }
                menuItem(vm.browseMode, "浏览") {
                    closeMenu()
                    vm.updateBrowseMode(true)
                }
            }
        }
    }

    // 浏览条目详情（可复制/打开/收藏）
    openedBrowse?.let { r ->
        ResultSheet(result = r, onDismiss = { openedBrowse = null }, vm = vm)
    }

    // 删除确认（取消收藏，删前确认与规则管理删除一致）
    if (showDeleteConfirm) {
        ConfirmDialog(
            title = "删除 ${selectedUrls.size} 条收藏？",
            message = "删除后无法恢复",
            confirmText = "删除",
            onDismiss = { showDeleteConfirm = false },
            onConfirm = {
                showDeleteConfirm = false
                selectedUrls.toList().forEach { vm.removeFavorite(it) }
                exitMultiSelect()
            },
        )
    }

    // 点收藏条目：同样走详情弹层（可复制/打开/取消收藏）
    opened?.let { f ->
        ResultSheet(
            result = SearchResultUi(
                title = f.title,
                url = f.url,
                size = f.size,
                time = f.time,
                source = f.source,
                kind = f.kind,
            ),
            onDismiss = { opened = null },
            vm = vm,
        )
    }
}

/** 浏览页：全部/热门/最新胶囊 + 卡片流，点卡片进详情，星标收藏。 */
@Composable
private fun BrowseContent(vm: SearchViewModel, onOpen: (SearchResultUi) -> Unit) {
    var showBrowseFilter by remember { mutableStateOf(false) }
    val visible = vm.browseVisibleResults
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("全部", "热门", "最新").forEachIndexed { i, label ->
                val selected = vm.browseFilter == i
                Box(
                    modifier = Modifier.clip(CircleShape)
                        .background(
                            if (selected) MiuixTheme.colorScheme.primary
                            else cardGray(),
                        )
                        .clickable { vm.updateBrowseFilter(i) }
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        fontSize = 15.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) {
                            MiuixTheme.colorScheme.onPrimary
                        } else {
                            MiuixTheme.colorScheme.onSurface
                        },
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            // 筛选钮：有筛选条件时漏斗染主色（与结果页一致）
            Box(
                modifier = Modifier.size(38.dp).clip(CircleShape)
                    .background(cardGray())
                    .clickable { showBrowseFilter = true },
                contentAlignment = Alignment.Center,
            ) {
                FunnelIcon(
                    tint = if (vm.browseFilterActive) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.size(19.dp),
                )
            }
            Box(
                modifier = Modifier.size(38.dp).clip(CircleShape)
                    .background(cardGray())
                    .clickable { vm.refreshBrowse() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MiuixIcons.Refresh,
                    contentDescription = "刷新",
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
        when {
            vm.browseLoading && vm.browseResults.isEmpty() -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "正在加载…",
                    color = MiuixTheme.colorScheme.secondary,
                    fontSize = 14.sp,
                )
            }
            vm.browseResults.isEmpty() -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = vm.browseError ?: "暂无内容",
                        color = MiuixTheme.colorScheme.secondary,
                        fontSize = 14.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier.clip(CircleShape)
                            .background(MiuixTheme.colorScheme.primary)
                            .clickable { vm.refreshBrowse() }
                            .padding(horizontal = 22.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "重试",
                            color = MiuixTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                    }
                }
            }
            visible.isEmpty() -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "没有符合筛选的内容",
                        color = MiuixTheme.colorScheme.secondary,
                        fontSize = 14.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier.clip(CircleShape)
                            .background(MiuixTheme.colorScheme.primary)
                            .clickable { vm.clearBrowseFilters() }
                            .padding(horizontal = 22.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "清除筛选",
                            color = MiuixTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                    }
                }
            }
            else -> {
                val browseLandscape = LocalLandscape.current
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp, end = 16.dp, top = 4.dp,
                        bottom = 16.dp + LocalFloatingBarInset.current,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val columns = if (browseLandscape) 2 else 1
                    items(visible.chunked(columns)) { chunk ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            chunk.forEach { r ->
                                Row(
                                    modifier = Modifier.weight(1f)
                                        .clip(glassCardShape(16.dp))
                                        .background(cardBackground())
                                        .glassEdge(glassCardShape(16.dp))
                                        .clickable { onOpen(r) }
                                        .padding(horizontal = 16.dp, vertical = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                                    ) {
                                        Text(
                                            text = r.title,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 17.sp,
                                            lineHeight = 23.8.sp,
                                            color = MiuixTheme.colorScheme.onSurface,
                                        )
                                        Box(modifier = Modifier.padding(top = 6.dp)) {
                                            ResultMetaLine(r)
                                        }
                                    }
                                    val fav = vm.isFavorite(r.url)
                                    Box(
                                        modifier = Modifier.size(36.dp).clip(CircleShape)
                                            .clickable { vm.toggleFavorite(r) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = if (fav) "★" else "☆",
                                            fontSize = 20.sp,
                                            color = if (fav) {
                                                MiuixTheme.colorScheme.primary
                                            } else {
                                                MiuixTheme.colorScheme.secondary
                                            },
                                        )
                                    }
                                }
                            }
                            if (chunk.size < columns) Box(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
    // 筛选开时返回先关筛选，不退浏览页（2026-12-27 预测性返回适配）
    BackHandler(enabled = showBrowseFilter) { showBrowseFilter = false }
    if (showBrowseFilter) {
        BrowseFilterSheet(vm = vm, onDismiss = { showBrowseFilter = false })
    }
}
