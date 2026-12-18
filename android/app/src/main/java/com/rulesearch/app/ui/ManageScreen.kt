package com.rulesearch.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.SelectAll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rulesearch.app.ImportResult
import com.rulesearch.app.RuleHealth
import com.rulesearch.app.RuleTestResult
import com.rulesearch.app.RuleUi
import com.rulesearch.app.RuleUpdate
import com.rulesearch.app.SearchViewModel
import com.rulesearch.app.UiStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 规则管理页（我的里的二级页面）：添加/检测/已添加列表，点行进详情。 */
@Composable
fun ManageTab(vm: SearchViewModel, onOpenStore: () -> Unit = {}) {
    val context = LocalContext.current
    val hyper = LocalUiStyle.current == UiStyle.HYPER
    val scope = rememberCoroutineScope()
    var selectedRule by remember { mutableStateOf<RuleUi?>(null) }
    var testingRule by remember { mutableStateOf<RuleUi?>(null) }
    var updates by remember { mutableStateOf<List<RuleUpdate>?>(null) }
    var checkingUpdates by remember { mutableStateOf(false) }
    var healthError by remember { mutableStateOf<Pair<String, RuleHealth>?>(null) }
    // 更新弹窗单条安装的状态：正在装 / 已装完（装完变“已安装”，弹窗不关）
    var applyingUpdates by remember { mutableStateOf<Set<String>>(emptySet()) }
    var installedUpdates by remember { mutableStateOf<Set<String>>(emptySet()) }
    // 长按多选删除
    var multiSelect by remember { mutableStateOf(false) }
    var selectedRules by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var batchDeleting by remember { mutableStateOf(false) }
    var showDelistedConfirm by remember { mutableStateOf(false) }
    var pendingDeleteRule by remember { mutableStateOf<RuleUi?>(null) }
    var deletingDelisted by remember { mutableStateOf(false) }

    // 进管理页对比一次商店清单：本地有、清单无的官方规则标已下线
    LaunchedEffect(Unit) {
        vm.refreshDelistedRules()
    }

    // 多选模式下系统返回先退出多选，不直接回上一级
    BackHandler(enabled = LocalPageActive.current && multiSelect) {
        multiSelect = false
        selectedRules = emptySet()
    }

    fun exitMultiSelect() {
        multiSelect = false
        selectedRules = emptySet()
    }

    // 多选时只有用户规则能选，内置规则不可选
    val deletableNames = vm.rules.filter { it.source == "user" }.map { it.name }.toSet()
    val allDeletableSelected = deletableNames.isNotEmpty() && deletableNames.all { it in selectedRules }

    val floating = LocalFloatingBarInset.current > 0.dp
    // 悬浮模式：多选功能借用胶囊（全选 / 删除所选 / 退出），不再叠底部操作栏
    RegisterCapsuleSelection(
        active = multiSelect,
        selection = CapsuleSelection(
            signature = "manage:${selectedRules.hashCode()}:${selectedRules.size}:$allDeletableSelected:$batchDeleting",
            countText = "已选 ${selectedRules.size}",
            actions = listOf(
                CapsuleAction(
                    label = if (allDeletableSelected) "取消全选" else "全选",
                    icon = MiuixIcons.SelectAll,
                ) {
                    selectedRules = if (allDeletableSelected) selectedRules - deletableNames
                    else selectedRules + deletableNames
                },
                CapsuleAction(
                    label = if (batchDeleting) "删除中…" else "删除",
                    icon = MiuixIcons.Delete,
                    enabled = selectedRules.isNotEmpty() && !batchDeleting,
                    kind = CapsuleActionKind.PRIMARY,
                ) { showDeleteConfirm = true },
            ),
            onExit = { exitMultiSelect() },
        ),
    )

    fun toast(msg: String) =
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    // 导入：选 YAML 文件 → 校验 → 写入用户规则目录
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val (displayName, bytes) = withContext(Dispatchers.IO) {
                val name = queryDisplayName(context, uri)
                val data = try {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > 20 * 1024 * 1024) return@use null
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                } catch (e: Exception) {
                    null
                }
                name to data
            }
            if (bytes == null || bytes.isEmpty()) {
                toast("文件读取失败")
                return@launch
            }
            val isZip = displayName.endsWith(".zip", ignoreCase = true) ||
                (bytes.size > 2 && bytes[0] == 'P'.code.toByte() &&
                    bytes[1] == 'K'.code.toByte())
            if (isZip) {
                toast(vm.importRuleZip(bytes).message)
            } else {
                val res: ImportResult =
                    vm.importRule(displayName, bytes.toString(Charsets.UTF_8))
                toast(if (res.ok) "已导入规则：${res.name}" else "导入失败：${res.error}")
            }
        }
    }

    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                try {
                    val stream = context.contentResolver.openOutputStream(uri, "wt")
                        ?: return@withContext false
                    stream.use { it.write(vm.exportRulesZip()) }
                    true
                } catch (e: Exception) {
                    false
                }
            }
            toast(if (ok) "已导出全部规则" else "导出失败")
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        // 标题行：规则管理 / 已选 N 条 + ✕
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(start = 24.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (multiSelect) "已选 ${selectedRules.size} 条" else "规则管理",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 32.sp,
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

        if (!vm.rulesLoaded) {
            Text(
                "搜索源加载中…",
                color = MiuixTheme.colorScheme.secondary,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
        } else if (vm.rules.isEmpty()) {
            // 零规则空态：包里不再带规则，给进规则商店的入口
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "暂无规则",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = "去规则商店挑几条，或导入已有规则包",
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Box(
                    modifier = Modifier.padding(top = 16.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MiuixTheme.colorScheme.primary)
                        .clickable { onOpenStore() }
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
                Box(
                    modifier = Modifier.padding(top = 12.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MiuixTheme.colorScheme.secondaryContainer)
                        .clickable { picker.launch("*/*") }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "导入规则包",
                        color = MiuixTheme.colorScheme.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        } else {
            // 第一张卡片：添加规则 / 检测全部 / 检查更新
            Column(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clip(glassCardShape(16.dp))
                    .background(cardBackground())
                    .glassEdge(glassCardShape(16.dp)),
            ) {
                ManageMenuRow(
                    title = "添加规则",
                    trailingText = "YAML / zip 规则包",
                    onClick = { picker.launch("*/*") },
                )
                ManageMenuRow(
                    title = "导出全部规则",
                    trailingText = "zip 打包",
                    onClick = { exportPicker.launch("rulesearch-rules.zip") },
                )
                val rp = vm.ruleTestProgress
                ManageMenuRow(
                    title = "检测全部",
                    trailingText = if (vm.testingAllRules) {
                        rp?.let { "检测中 ${it.first}/${it.second}…" } ?: "检测中…"
                    } else null,
                    onClick = { if (!vm.testingAllRules) vm.testAllRules() },
                )
                ManageMenuRow(
                    title = "检查更新",
                    trailingText = if (checkingUpdates) "检查中…" else null,
                    onClick = {
                        if (!checkingUpdates) {
                            // 新一轮检查：上一轮的单条安装状态清掉
                            installedUpdates = emptySet()
                            applyingUpdates = emptySet()
                            scope.launch {
                                checkingUpdates = true
                                val result = vm.checkRuleUpdates()
                                checkingUpdates = false
                                // Like the app update check: no dialog when nothing to update, bottom Toast only
                                val available = result.filter { it.error == null && it.newVersion.isNotBlank() }
                                when {
                                    available.isNotEmpty() -> updates = result
                                    result.any { it.error != null } -> toast("检查失败，请稍后再试")
                                    else -> toast("所有规则都是最新")
                                }
                            }
                        }
                    },
                )
            }

            // 已下线提示：商店已移除但本地还装着，可一键删除
            val delisted = vm.rules.filter { it.name in vm.delistedRules }
            if (delisted.isNotEmpty() && !multiSelect) {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp)
                        .clip(glassCardShape(16.dp))
                        .background(cardBackground())
                        .glassEdge(glassCardShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    Text(
                        text = "有 ${delisted.size} 条规则已下线",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = MiuixTheme.colorScheme.error,
                    )
                    Text(
                        text = delisted.joinToString("、") { it.name } +
                            " 已从规则商店移除，不再更新，可删除。",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.secondary,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Box(
                        modifier = Modifier.padding(top = 12.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MiuixTheme.colorScheme.primary)
                            .clickable(enabled = !deletingDelisted) {
                                showDelistedConfirm = true
                            }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (deletingDelisted) "删除中…" else "一键删除已下线规则",
                            color = MiuixTheme.colorScheme.onPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            // 规则列表：按网盘/磁力分组，一组一张卡，卡内靠留白分行、无分割线
            val ruleGroups = listOf(
                "网盘" to vm.rules.filter { it.type != "magnet" },
                "磁力" to vm.rules.filter { it.type == "magnet" },
            )
            ruleGroups.forEach { (groupName, groupRules) ->
                if (groupRules.isNotEmpty()) {
                    if (hyper) {
                        SmallTitle(
                            text = groupName,
                            insideMargin = PaddingValues(start = 20.dp, top = 16.dp, bottom = 8.dp),
                        )
                    } else {
                        Text(
                            text = groupName,
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.secondary,
                            modifier = Modifier.padding(start = 24.dp, top = 16.dp, bottom = 8.dp),
                        )
                    }
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(glassCardShape(16.dp))
                            .background(cardBackground())
                            .glassEdge(glassCardShape(16.dp)),
                    ) {
                        groupRules.forEach { rule ->
                            RuleListRow(
                                rule = rule,
                                enabled = vm.isRuleEnabled(rule.name),
                                health = vm.ruleHealth[rule.name],
                                delisted = rule.name in vm.delistedRules,
                                multiSelect = multiSelect,
                                checked = rule.name in selectedRules,
                                checkEnabled = rule.source == "user",
                                onClick = {
                                    if (multiSelect) {
                                        if (rule.source == "user") {
                                            selectedRules = if (rule.name in selectedRules) selectedRules - rule.name
                                            else selectedRules + rule.name
                                        }
                                    } else {
                                        selectedRule = rule
                                    }
                                },
                                onToggle = { vm.setRuleEnabled(rule.name, it) },
                                onCheckedChange = { checked ->
                                    selectedRules = if (checked) selectedRules + rule.name
                                    else selectedRules - rule.name
                                },
                                onLongClick = {
                                    if (!multiSelect) {
                                        if (rule.source == "user") {
                                            multiSelect = true
                                            selectedRules = setOf(rule.name)
                                        } else {
                                            toast("内置规则不能删除")
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height((if (multiSelect && !floating) 96.dp else 24.dp) + LocalFloatingBarInset.current))
        }
    }

        // 底部悬浮操作栏（多选模式；悬浮胶囊模式借用胶囊，不再叠一层）
        if (multiSelect && !floating) {
            Row(
                modifier = Modifier.align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 12.dp + LocalFloatingBarInset.current)
                    .then(if (LocalGlass.current.active) Modifier else Modifier.shadow(elevation = 10.dp, shape = glassCardShape(16.dp)))
                    .glassSurface(glassCardShape(16.dp), cardBackground())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (allDeletableSelected) "取消全选" else "全选",
                    fontSize = 15.sp,
                    fontWeight = if (LocalUiStyle.current == UiStyle.HYPER) FontWeight.Bold else FontWeight.Medium,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp))
                        .clickable {
                            selectedRules = if (allDeletableSelected) selectedRules - deletableNames
                            else selectedRules + deletableNames
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(12.dp))
                        .background(
                            if (selectedRules.isEmpty() || batchDeleting) MiuixTheme.colorScheme.outline
                            else MiuixTheme.colorScheme.primary,
                        )
                        .clickable(enabled = selectedRules.isNotEmpty() && !batchDeleting) {
                            showDeleteConfirm = true
                        }
                        .padding(
                            horizontal = if (LocalUiStyle.current == UiStyle.HYPER) 24.dp else 20.dp,
                            vertical = if (LocalUiStyle.current == UiStyle.HYPER) 12.dp else 10.dp,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (batchDeleting) "删除中…" else "删除所选（${selectedRules.size}）",
                        color = MiuixTheme.colorScheme.onPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }

    // 规则详情弹窗：开关 + 测试/导出/删除
    selectedRule?.let { rule ->
        RuleDetailDialog(
            rule = rule,
            enabled = vm.isRuleEnabled(rule.name),
            health = vm.ruleHealth[rule.name],
            onToggle = { vm.setRuleEnabled(rule.name, it) },
            onTest = {
                selectedRule = null
                testingRule = rule
            },
            onExport = {
                scope.launch {
                    val yaml = vm.getRuleYaml(rule.name)
                    if (yaml.isBlank()) {
                        toast("导出失败")
                        return@launch
                    }
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, yaml)
                        putExtra(Intent.EXTRA_SUBJECT, "${rule.name}.yaml")
                    }
                    try {
                        context.startActivity(
                            Intent.createChooser(intent, "导出规则"),
                        )
                    } catch (_: Exception) {
                        toast("没有可用的分享应用")
                    }
                }
            },
            onDelete = { pendingDeleteRule = rule },
            onHealthClick = { healthError = rule.name to it },
            onDismiss = { selectedRule = null },
        )
    }

    // 单规则测试弹窗
    testingRule?.let { rule ->
        RuleTestDialog(rule = rule, vm = vm, onDismiss = { testingRule = null })
    }

    // 一键检测的失败原因弹窗
    healthError?.let { (name, health) ->
        Dialog(onDismissRequest = { healthError = null }) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                insideMargin = PaddingValues(20.dp),
                colors = glassCardColors(),
            ) {
                Text(
                    text = "检测失败：$name",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
                Text(
                    text = health.error ?: "未知错误",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Button(
                    onClick = { healthError = null },
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                ) {
                    Text("关闭")
                }
            }
        }
    }

    // 更新检查结果弹窗
    updates?.let { list ->
        UpdateDialog(
            updates = list,
            onDismiss = { updates = null },
            onApplyOne = { u ->
                if (u.name !in applyingUpdates && u.name !in installedUpdates) {
                    scope.launch {
                        applyingUpdates = applyingUpdates + u.name
                        val ok = vm.applyRuleUpdate(u.name, u.newYaml, u.file)
                        applyingUpdates = applyingUpdates - u.name
                        if (ok) installedUpdates = installedUpdates + u.name
                        else toast("安装失败，请稍后再试")
                    }
                }
            },
            applyingNames = applyingUpdates,
            installedNames = installedUpdates,
            onApplyAll = {
                scope.launch {
                    var added = 0
                    var updated = 0
                    var failed = 0
                    list.filter {
                        it.error == null && it.newVersion.isNotBlank() &&
                            it.name !in applyingUpdates && it.name !in installedUpdates
                    }.forEach { u ->
                        applyingUpdates = applyingUpdates + u.name
                        val ok = vm.applyRuleUpdate(u.name, u.newYaml, u.file)
                        applyingUpdates = applyingUpdates - u.name
                        if (ok) {
                            installedUpdates = installedUpdates + u.name
                            if (u.isNew) added++ else updated++
                        } else {
                            failed++
                        }
                    }
                    updates = null
                    val parts = mutableListOf<String>()
                    if (added > 0) parts += "已添加 $added 条"
                    if (updated > 0) parts += "已更新 $updated 条"
                    if (failed > 0) parts += "$failed 条失败"
                    toast(parts.joinToString("，"))
                }
            },
        )
    }

    // 单条删除确认（与批量删除一致，防误触不可恢复）
    pendingDeleteRule?.let { rule ->
        Dialog(onDismissRequest = { pendingDeleteRule = null }) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                insideMargin = PaddingValues(20.dp),
                colors = glassCardColors(),
            ) {
                Text(
                    text = "删除规则「${rule.name}」？",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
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
                        onClick = { pendingDeleteRule = null },
                        modifier = Modifier.weight(1f),
                    ) { Text("取消") }
                    Button(
                        onClick = {
                            pendingDeleteRule = null
                            scope.launch {
                                val ok = vm.deleteUserRule(rule.name)
                                toast(if (ok) "已删除规则：${rule.name}" else "删除失败")
                                if (ok) selectedRule = null
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text("删除") }
                }
            }
        }
    }

    // 已下线一键删除确认弹窗
    if (showDelistedConfirm) {
        Dialog(onDismissRequest = { showDelistedConfirm = false }) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                insideMargin = PaddingValues(20.dp),
                colors = glassCardColors(),
            ) {
                Text(
                    text = "删除 ${vm.delistedRules.size} 条已下线规则？",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
                Text(
                    text = vm.delistedRules.joinToString("、") +
                        " 已从规则商店移除，删除后无法恢复。",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { showDelistedConfirm = false },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("取消")
                    }
                    Button(
                        onClick = {
                            showDelistedConfirm = false
                            scope.launch {
                                deletingDelisted = true
                                val (done, failed) = vm.deleteDelistedRules()
                                deletingDelisted = false
                                toast(
                                    if (failed == 0) "已删除 $done 条已下线规则"
                                    else "已删除 $done 条，$failed 条失败",
                                )
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("删除")
                    }
                }
            }
        }
    }

    // 批量删除确认弹窗
    if (showDeleteConfirm) {
        Dialog(onDismissRequest = { showDeleteConfirm = false }) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                insideMargin = PaddingValues(20.dp),
                colors = glassCardColors(),
            ) {
                Text(
                    text = "删除 ${selectedRules.size} 条规则？",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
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
                            scope.launch {
                                batchDeleting = true
                                var done = 0
                                var failed = 0
                                selectedRules.toList().forEach { name ->
                                    if (vm.deleteUserRule(name)) done++ else failed++
                                }
                                batchDeleting = false
                                exitMultiSelect()
                                toast(
                                    if (failed == 0) "已删除 $done 条规则"
                                    else "已删除 $done 条，$failed 条失败",
                                )
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("删除")
                    }
                }
            }
        }
    }
}

/** 第一张卡片里的菜单行：标题 + 右侧箭头。 */
@Composable
private fun ManageMenuRow(
    title: String,
    trailingText: String? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            fontWeight = FontWeight.Medium,
            fontSize = 17.sp,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (trailingText != null) {
                Text(
                    text = trailingText,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.secondary,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
            Text(
                text = "›",
                fontSize = 16.sp,
                color = MiuixTheme.colorScheme.secondary,
            )
        }
    }
}

/** 规则列表行（B 样式）：两行，第一行规则名，第二行 v版本 · 类型 · 检测状态。 */
@Composable
private fun RuleListRow(
    rule: RuleUi,
    enabled: Boolean,
    health: RuleHealth?,
    delisted: Boolean = false,
    multiSelect: Boolean,
    checked: Boolean,
    checkEnabled: Boolean,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onCheckedChange: (Boolean) -> Unit,
    onLongClick: () -> Unit,
) {
    // 已失效整行置灰；测有效后恢复正常颜色
    val invalid = delisted || (health != null && !health.ok)
    val nameColor = if (invalid) MiuixTheme.colorScheme.secondary else MiuixTheme.colorScheme.onSurface
    val subText = buildAnnotatedString {
        val parts = mutableListOf<String>()
        if (rule.version.isNotBlank()) parts += "v${rule.version}"
        parts += if (rule.type == "magnet") "磁力" else "网盘"
        append(parts.joinToString(" · "))
        if (delisted) {
            withStyle(SpanStyle(color = Color(0xFFFF9500))) {
                append(" · 已下线")
            }
        }
        if (health != null) {
            if (health.ok) {
                withStyle(SpanStyle(color = Color(0xFF34C759))) {
                    append(" · 有效")
                }
            } else {
                append(" · 已失效")
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = rule.name,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = nameColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subText,
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (multiSelect) {
            // 复选框放在原开关的位置；内置规则灰色、不可选
            Box(
                modifier = Modifier.padding(start = 12.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            !checkEnabled -> MiuixTheme.colorScheme.outline
                            checked -> MiuixTheme.colorScheme.primary
                            else -> Color.Transparent
                        },
                    )
                    .border(
                        1.5.dp,
                        when {
                            !checkEnabled -> MiuixTheme.colorScheme.outline
                            checked -> MiuixTheme.colorScheme.primary
                            else -> MiuixTheme.colorScheme.secondary
                        },
                        CircleShape,
                    )
                    .then(
                        if (checkEnabled) Modifier.clickable { onCheckedChange(!checked) }
                        else Modifier,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (checked) {
                    Text(
                        text = "✓",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.onPrimary,
                    )
                }
            }
        } else {
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}

/** 规则详情弹窗：开关 + 类型/版本/健康 + 测试/导出/删除。 */
@Composable
private fun RuleDetailDialog(
    rule: RuleUi,
    enabled: Boolean,
    health: RuleHealth?,
    onToggle: (Boolean) -> Unit,
    onTest: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    onHealthClick: (RuleHealth) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
            insideMargin = PaddingValues(20.dp),
            colors = glassCardColors(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = rule.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .background(
                                    MiuixTheme.colorScheme.primaryContainer,
                                    RoundedCornerShape(6.dp),
                                )
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = if (rule.type == "magnet") "磁力" else "网盘",
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        if (rule.version.isNotBlank()) {
                            Text(
                                text = "v${rule.version}",
                                fontSize = 11.sp,
                                color = MiuixTheme.colorScheme.secondary,
                                modifier = Modifier.padding(start = 8.dp, top = 6.dp),
                            )
                        }
                        if (rule.source == "user") {
                            Box(
                                modifier = Modifier
                                    .padding(start = 8.dp, top = 6.dp)
                                    .background(
                                        MiuixTheme.colorScheme.secondaryContainer,
                                        RoundedCornerShape(6.dp),
                                    )
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "自建",
                                    fontSize = 10.sp,
                                    color = MiuixTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                        }
                    }
                    // 健康状态
                    if (health != null) {
                        val ok = health.ok
                        Text(
                            text = if (ok) "检测正常 · ${health.count} 条" else "检测异常 · 看原因",
                            fontSize = 12.sp,
                            color = if (ok) Color(0xFF34C759) else MiuixTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 8.dp)
                                .then(
                                    if (!ok && health.error != null)
                                        Modifier.clickable { onHealthClick(health) }
                                    else Modifier,
                                ),
                        )
                    }
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = onToggle,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onTest,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("测试")
                }
                Button(
                    onClick = onExport,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("导出")
                }
            }
            if (rule.source == "user") {
                Button(
                    onClick = onDelete,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Text("删除规则")
                }
            }
        }
    }
}

/** 查文件选择器返回的文件名。 */
private fun queryDisplayName(context: Context, uri: Uri): String {
    try {
        context.contentResolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null,
        )?.use { c ->
            if (c.moveToFirst()) return c.getString(0) ?: "rule.yaml"
        }
    } catch (e: Exception) {
    }
    return "rule.yaml"
}

/** 单规则测试弹窗：点测试直接跑默认关键词，看耗时/条数/错误。 */
@Composable
private fun RuleTestDialog(rule: RuleUi, vm: SearchViewModel, onDismiss: () -> Unit) {
    var running by remember { mutableStateOf(true) }
    var result by remember { mutableStateOf<RuleTestResult?>(null) }
    val keyword = vm.keyword.trim().ifBlank { "三体" }

    LaunchedEffect(rule.name) {
        result = vm.testRule(rule.name, keyword)
        running = false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp),
            insideMargin = PaddingValues(20.dp),
            colors = glassCardColors(),
        ) {
            Text(
                text = "测试：" + rule.name,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
            )
            Text(
                text = "关键词：" + keyword,
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.secondary,
                modifier = Modifier.padding(top = 8.dp),
            )
            if (running) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.padding(end = 8.dp))
                    Text(
                        text = "测试中…",
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.secondary,
                    )
                }
            }
            result?.let { r ->
                Text(
                    text = "用时 " + r.elapsedMs + "ms · " + r.results.size + " 条结果",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 12.dp),
                )
                r.error?.let {
                    Text(
                        text = "错误：" + it,
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                r.results.take(8).forEach { item ->
                    Text(
                        text = "• " + item.title,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            ) {
                Text("关闭")
            }
        }
    }
}

/** 规则更新检查结果弹窗，沿用软件检查更新的弹窗样式。 */
@Composable
private fun UpdateDialog(
    updates: List<RuleUpdate>,
    onDismiss: () -> Unit,
    onApplyAll: () -> Unit,
    onApplyOne: (RuleUpdate) -> Unit = {},
    applyingNames: Set<String> = emptySet(),
    installedNames: Set<String> = emptySet(),
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .glassSimulated(glassCardShape(16.dp), cardBackground())
                .padding(20.dp),
        ) {
            Text(
                text = "规则更新",
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            val available = updates.filter { it.error == null && it.newVersion.isNotBlank() }
            val failed = updates.filter { it.error != null }
            if (available.isNotEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    available.forEach { u ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f, fill = false)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = u.name,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (u.isNew) {
                                        Text(
                                            text = "新增",
                                            fontSize = 11.sp,
                                            color = MiuixTheme.colorScheme.primary,
                                            modifier = Modifier.padding(start = 6.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = if (u.isNew) {
                                        "新规则 · v${u.newVersion}"
                                    } else if (u.localModified &&
                                        u.currentVersion == u.newVersion
                                    ) {
                                        "本地内容与商店不一致，更新将覆盖本地改动"
                                    } else {
                                        "${u.currentVersion.ifBlank { "?" }} → ${u.newVersion}" +
                                            if (u.localModified) "（将覆盖本地改动）" else ""
                                    },
                                    fontSize = 13.sp,
                                    color = MiuixTheme.colorScheme.secondary,
                                )
                            }
                            val installed = u.name in installedNames
                            val applying = u.name in applyingNames
                            Box(
                                modifier = Modifier.padding(start = 12.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (installed) MiuixTheme.colorScheme.outline
                                        else MiuixTheme.colorScheme.primary,
                                    )
                                    .clickable(enabled = !installed && !applying) { onApplyOne(u) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = when {
                                        installed -> "已安装"
                                        applying -> "安装中…"
                                        u.isNew -> "安装"
                                        else -> "更新"
                                    },
                                    color = MiuixTheme.colorScheme.onPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
            failed.forEach { u ->
                Text(
                    text = "${u.name}：${u.error}",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (available.isNotEmpty()) {
                    Box(
                        modifier = Modifier.weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MiuixTheme.colorScheme.primary)
                            .clickable { onApplyAll() }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(text = "全部更新", color = MiuixTheme.colorScheme.onPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Box(
                    modifier = Modifier.weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MiuixTheme.colorScheme.outline)
                        .clickable { onDismiss() }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "关闭", fontSize = 15.sp)
                }
            }
        }
    }
}
