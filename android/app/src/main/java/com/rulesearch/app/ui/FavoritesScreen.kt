package com.rulesearch.app.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.SelectAll
import top.yukonga.miuix.kmp.icon.extended.Share
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 收藏页（底部 dock 的"收藏"标签）。长按条目进入多选：全选 / 复制 / 分享 / 删除所选。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FavoritesTab(vm: SearchViewModel) {
    var opened by remember { mutableStateOf<FavoriteUi?>(null) }
    val hyper = LocalUiStyle.current == UiStyle.HYPER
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

    val allUrls = vm.favorites.map { it.url }.toSet()
    val allSelected = allUrls.isNotEmpty() && allUrls.all { it in selectedUrls }
    val selectedFavorites = vm.favorites.filter { it.url in selectedUrls }

    fun toggleAll() {
        selectedUrls = if (allSelected) emptySet() else allUrls
    }

    fun copySelected() {
        val text = selectedFavorites.joinToString("\n") { it.url }
        clipboard.setText(AnnotatedString(text))
        Toast.makeText(context, "已复制 ${selectedFavorites.size} 条链接", Toast.LENGTH_SHORT).show()
    }

    fun shareSelected() {
        val text = selectedFavorites.joinToString("\n\n") { "${it.title}\n${it.url}" }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "分享链接"))
    }

    val floating = LocalFloatingBarInset.current > 0.dp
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
                .padding(start = 24.dp, end = 20.dp, top = 64.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (multiSelect && !floating) "已选 ${selectedUrls.size} 项" else "收藏",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 32.sp,
                color = MiuixTheme.colorScheme.onSurface,
            )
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
        if (vm.favorites.isEmpty()) {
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
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp, top = 4.dp,
                    bottom = (if (multiSelect && !floating) 96.dp else 16.dp) +
                        LocalFloatingBarInset.current,
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(vm.favorites) { f ->
                    val asResult = SearchResultUi(
                        title = f.title,
                        url = f.url,
                        size = f.size,
                        time = f.time,
                        source = f.source,
                        kind = f.kind,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth()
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

    // 删除确认（取消收藏，删前确认与规则管理删除一致）
    if (showDeleteConfirm) {
        Dialog(onDismissRequest = { showDeleteConfirm = false }) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                insideMargin = PaddingValues(20.dp),
                colors = glassCardColors(),
            ) {
                Text(
                    text = "删除 ${selectedUrls.size} 条收藏？",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = "删除后无法恢复",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { showDeleteConfirm = false },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("取消")
                    }
                    Button(
                        onClick = {
                            showDeleteConfirm = false
                            selectedUrls.toList().forEach { vm.removeFavorite(it) }
                            exitMultiSelect()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("删除")
                    }
                }
            }
        }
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
