package com.rulesearch.app.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.rulesearch.app.SearchViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 内容过滤页（"我的"里的二级页面）：矩形统计块 + 列表，添加走底部 sheet。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlocklistPage(vm: SearchViewModel) {
    var input by remember { mutableStateOf("") }
    var showAddSheet by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(uri)
                        ?.bufferedReader()?.readText()
                } catch (e: Exception) {
                    null
                }
            }
            if (text == null) {
                toast("文件读取失败")
            } else {
                val (added, skipped) = vm.addBlockedWords(text.lines())
                toast("导入完成：新增 $added 条，跳过 $skipped 条")
            }
        }
    }
    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val stream = context.contentResolver.openOutputStream(uri, "wt")
                        ?: return@withContext false
                    stream.use {
                        it.write(vm.blockedWords.joinToString("\n")
                            .toByteArray(Charsets.UTF_8))
                    }
                    true
                } catch (e: Exception) {
                    false
                }
            }
            toast(if (ok) "已导出过滤词" else "导出失败")
        }
    }
    var showClearConfirm by remember { mutableStateOf(false) }
    // 多选删除模式：长按列表项进入
    var selectionMode by remember { mutableStateOf(false) }
    var selectedWords by remember { mutableStateOf<Set<String>>(emptySet()) }
    fun exitSelection() {
        selectionMode = false
        selectedWords = emptySet()
    }
    // 多选模式下按返回先退出多选，不直接回上级菜单
    BackHandler(enabled = LocalPageActive.current && selectionMode) { exitSelection() }
    val userWords = vm.blockedWords
    val floating = LocalFloatingBarInset.current > 0.dp
    // 悬浮模式：多选功能借用胶囊（删除 / 退出），标题行不再放按钮
    RegisterCapsuleSelection(
        active = selectionMode,
        selection = CapsuleSelection(
            signature = "blocklist:${selectedWords.hashCode()}:${selectedWords.size}",
            countText = "已选 ${selectedWords.size}",
            actions = listOf(
                CapsuleAction(
                    label = "删除",
                    icon = MiuixIcons.Delete,
                    enabled = selectedWords.isNotEmpty(),
                    kind = CapsuleActionKind.PRIMARY,
                ) {
                    vm.removeBlockedWords(selectedWords)
                    exitSelection()
                },
            ),
            onExit = { exitSelection() },
        ),
    )
    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 12.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (selectionMode) "已选 ${selectedWords.size} 项" else "内容过滤",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 32.sp,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!selectionMode) {
                    Box(
                        modifier = Modifier.clip(CircleShape)
                            .background(MiuixTheme.colorScheme.primary)
                            .clickable { showAddSheet = true }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "+ 添加",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.onPrimary,
                        )
                    }
                }
                if (selectionMode && !floating) {
                    TextButton(
                        text = "删除",
                        onClick = {
                            vm.removeBlockedWords(selectedWords)
                            exitSelection()
                        },
                    )
                    TextButton(
                        text = "取消",
                        onClick = { exitSelection() },
                    )
                }
            }
        }
        // 白色矩形统计块：左小字、右大数字，无图标
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 2.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(cardBackground())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "累计已过滤",
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.secondary,
            )
            Text(
                text = "${vm.totalFiltered}",
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MiuixTheme.colorScheme.onSurface,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(cardBackground())
                .clickable { vm.updateBuiltinFilterEnabled(!vm.builtinFilterEnabled) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "内置过滤词表 · ${vm.builtinBlockedWords.size} 个",
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.secondary,
            )
            Text(
                text = if (vm.builtinFilterEnabled) "已开启" else "已关闭",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.primary,
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp + LocalFloatingBarInset.current),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 自建词语：可删除
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "我的过滤词 · ${userWords.size} 个",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.secondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (userWords.isNotEmpty()) {
                        Text(
                            text = "导出",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.clickable {
                                exportPicker.launch("blocked_words.txt")
                            },
                        )
                        Text(
                            text = "清空",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 4.dp)
                                .clickable { showClearConfirm = true },
                        )
                    }
                    }
                }
            }
            if (userWords.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth()
                            .clip(glassCardShape(16.dp))
                            .background(cardBackground())
                            .glassEdge(glassCardShape(16.dp))
                            .padding(16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "暂无过滤词，添加后生效",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.secondary,
                        )
                    }
                }
            } else {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth()
                            .clip(glassCardShape(16.dp))
                            .background(cardBackground())
                            .glassEdge(glassCardShape(16.dp))
                            .padding(vertical = 4.dp),
                    ) {
                        Column {
                            userWords.forEachIndexed { i, w ->
                                val selected = w in selectedWords
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .combinedClickable(
                                            onClick = {
                                                if (selectionMode) {
                                                    selectedWords =
                                                        if (selected) selectedWords - w
                                                        else selectedWords + w
                                                }
                                            },
                                            onLongClick = {
                                                if (!selectionMode) {
                                                    selectionMode = true
                                                    selectedWords = setOf(w)
                                                }
                                            },
                                        )
                                        .padding(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = w,
                                        fontSize = 17.sp,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    // 勾选框放尾部；多选/正常两种模式行高一致
                                    if (selectionMode) {
                                        Box(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (selected) MiuixTheme.colorScheme.primary
                                                    else MiuixTheme.colorScheme.surfaceContainerHighest,
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (selected) {
                                                Icon(
                                                    imageVector = Icons.Filled.Check,
                                                    contentDescription = null,
                                                    tint = MiuixTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.size(13.dp),
                                                )
                                            }
                                        }
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(cardGray())
                                                .padding(0.dp)
                                                .clickable { vm.removeBlockedWord(w) },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = "×",
                                                fontSize = 16.sp,
                                                color = MiuixTheme.colorScheme.secondary,
                                            )
                                        }
                                    }
                                }
                                if (i < userWords.size - 1) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth()
                                            .padding(horizontal = 16.dp)
                                            .height(1.dp)
                                            .background(MiuixTheme.colorScheme.secondary.copy(alpha = 0.12f)),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            item {
                Text(
                    text = "内置过滤词（只读，点上方开关可整体关闭）",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                )
            }
            item {
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .clip(glassCardShape(16.dp))
                        .background(cardBackground())
                        .glassEdge(glassCardShape(16.dp))
                        .padding(16.dp),
                ) {
                    Text(
                        text = vm.builtinBlockedWords.joinToString("、"),
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.secondary,
                    )
                }
            }
        }
    }

if (showAddSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAddSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = glassContainerColor(cardBackground()),
        ) {
            SheetWindowBlur()
            Column(
                modifier = Modifier.fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "添加过滤词",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Box(
                        modifier = Modifier.clip(CircleShape)
                            .background(MiuixTheme.colorScheme.secondaryContainer)
                            .clickable {
                                showAddSheet = false
                                importPicker.launch("text/plain")
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "导入文件",
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                TextField(
                    value = input,
                    onValueChange = { input = it },
                    label = "输入或粘贴，一行一个",
                    useLabelAsPlaceholder = true,
                    modifier = Modifier.fillMaxWidth()
                        .padding(top = 16.dp)
                        .heightIn(min = 120.dp, max = 240.dp),
                )
                Text(
                    text = "重复的词会自动跳过 · 导入文件为一行一词的 txt",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier.weight(1f)
                            .clip(CircleShape)
                            .background(MiuixTheme.colorScheme.secondaryContainer)
                            .clickable { showAddSheet = false }
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "取消",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                    Box(
                        modifier = Modifier.weight(1f)
                            .clip(CircleShape)
                            .background(MiuixTheme.colorScheme.primary)
                            .clickable {
                                if (input.isBlank()) {
                                    toast("先输入过滤词")
                                } else {
                                    val (added, skipped) =
                                        vm.addBlockedWords(input.lines())
                                    toast("新增 $added 条，跳过 $skipped 条")
                                    input = ""
                                    showAddSheet = false
                                }
                            }
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "添加",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = MiuixTheme.colorScheme.onPrimary,
                        )
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        Dialog(onDismissRequest = { showClearConfirm = false }) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                insideMargin = PaddingValues(20.dp),
                colors = glassCardColors(),
            ) {
                Text(
                    text = "清空确认",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
                Text(
                    text = "确定清空全部自建过滤词吗？内置词表不受影响。",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                ) {
                    TextButton(
                        text = "取消",
                        onClick = { showClearConfirm = false },
                    )
                    Button(
                        onClick = {
                            vm.clearBlockedWords()
                            showClearConfirm = false
                        },
                    ) {
                        Text("清空")
                    }
                }
            }
        }
    }
}
