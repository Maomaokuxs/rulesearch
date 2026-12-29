#!/usr/bin/env python3
"""RuleSearch 压力测试（可复用）。

原理：HyperOS 拒绝 adb 点按注入，改走 VM 钩子——临时把压力钩子打进
SearchViewModel/AppRoot/MainActivity，构建装机后用深链
rulesearch://search?stress=1 触发，钩子在应用内循环切换全部设置、
页面与功能并打 RSSTRESS 日志，结束恢复用户原设置；脚本随后撤钩子、
重建干净包装回。钩子不进正式版。

用法：python3 tools/stress_test.py [adb序列号] [--selection-only]
设备序列号传参数或设环境变量 RS_DEVICE。--selection-only 只跑多选胶囊项。
覆盖：悬浮/非悬浮/经典三种底栏模式下结果/收藏/足迹/规则管理/规则商店/
内容过滤逐个调出多选并验证胶囊出现（同类页面只测代表，不逐个重复）、
全部页面/菜单项点击进出（我的 9 个二级页、关于->许可->详情抽测一条、
搜索页、结果详情弹层、收藏/足迹增删、镜像开关、品牌筛选，HYPER+经典各一轮）、
页面/设置循环、已下线提示、失效解封（过期/版本变化）、
备份恢复（坏包拒绝+往返）、更新下载校验、搜索改词打断、
零规则导入入口的导入路径、内置过滤强制生效、浏览页切换/筛选/热门最新/独立页/下拉切标签收回、主页历史开关等新逻辑。
"""
import os
import shutil
import subprocess
import sys
import time
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
_args = [a for a in sys.argv[1:] if not a.startswith("--")]
DEVICE = _args[0] if _args else os.environ.get("RS_DEVICE", "")
SELECTION_ONLY = "--selection-only" in sys.argv
PKG = "com.rulesearch.app"
VM = ROOT / "android/app/src/main/java/com/rulesearch/app/SearchViewModel.kt"
APP_ROOT = ROOT / "android/app/src/main/java/com/rulesearch/app/ui/AppRoot.kt"
MAIN = ROOT / "android/app/src/main/java/com/rulesearch/app/MainActivity.kt"
MINE = ROOT / "android/app/src/main/java/com/rulesearch/app/ui/MineScreen.kt"
SEARCH_TAB = ROOT / "android/app/src/main/java/com/rulesearch/app/ui/SearchTab.kt"
UI = ROOT / "android/app/src/main/java/com/rulesearch/app/ui"
# 多选胶囊覆盖：各页多选状态是页面本地 state，钩子按 key 触发；
# 同类页面只测代表（六页各一份独立实现），不逐个重复
SELECTION_HOOKS = {
    UI / "FavoritesScreen.kt": ("favorites", "multiSelect"),
    UI / "FootprintsScreen.kt": ("footprints", "selectionMode"),
    UI / "ManageScreen.kt": ("manage", "multiSelect"),
    UI / "RuleStoreScreen.kt": ("store", "multiSelect"),
    UI / "SettingsScreen.kt": ("blocklist", "selectionMode"),
}
HOOK_FILES = (VM, APP_ROOT, MAIN, MINE, SEARCH_TAB, *SELECTION_HOOKS)
APK = ROOT / "android/app/build/outputs/apk/release/app-release.apk"
GRADLE = Path.home() / "tools/gradle-9.8.0/bin/gradle"

HARNESS = r'''
    // ===== 压力测试钩子（tools/stress_test.py 临时打入，测完撤掉，不进正式版）=====
    private var stressRunning = false
    // 全页面点击钩子状态：MineTab/SearchTab 临时钩子读写，测完随钩子撤掉
    var stressNavRequest by mutableStateOf<String?>(null)
    var stressNavCurrent by mutableStateOf<String?>(null)
    var stressLicenseTotal by mutableIntStateOf(0)
    var stressSearchToggle by mutableIntStateOf(0)
    var stressSearchOpen by mutableStateOf(false)
    var stressSheetRequest by mutableIntStateOf(0)
    // 多选胶囊钩子状态：各页临时钩子读 request 触发多选，
    // AppRoot 临时钩子回写胶囊实际可见性（与 AnimatedVisibility 同一变量）
    var stressSelectionRequest by mutableStateOf<String?>(null)
    var stressCapsuleSignature by mutableStateOf<String?>(null)
    var stressCapsuleBarVisible by mutableStateOf(false)
    var stressCapsuleOverlayVisible by mutableStateOf(false)
    // 收藏下拉切标签收回钩子：request 触发开菜单，open 回写实际状态
    var stressBrowseMenuRequest by mutableIntStateOf(0)
    var stressBrowseMenuOpen by mutableStateOf(false)
    fun runStressTest(goTab: (Int) -> Unit, selectionOnly: Boolean = false) {
        if (stressRunning) return
        stressRunning = true
        viewModelScope.launch {
            val tag = "RSSTRESS"
            var pass = 0
            var fail = 0
            suspend fun step(name: String, block: suspend () -> String) {
                try {
                    val info = block()
                    pass++
                    android.util.Log.i(tag, "STEP $name OK $info")
                } catch (e: Exception) {
                    fail++
                    android.util.Log.i(tag, "STEP $name FAIL ${e.javaClass.simpleName}: ${e.message}")
                }
            }
            // 原设置快照，结束全部恢复
            val oTheme = themeMode; val oStyle = uiStyle; val oAccent = accentColor
            val oGlass = glassEffect; val oGlobal = glassGlobal; val oPred = predictiveBack
            val oFont = appFont; val oMask = backgroundMask; val oAuto = autoCheckUpdate
            val oOnly = onlyReachable; val oKeyword = keyword; val oHistory = history
            val oDisabled = disabledRules
            val oHealth = ruleHealth; val oDelisted = delistedRules
            val oMirror = mirrorSourceEnabled; val oHiddenBrands = hiddenPanBrands
            val oBrowseMode = browseMode; val oBrowseStandalone = browseStandalone
            val oHomeHistory = homeHistoryVisible
            android.util.Log.i(tag, "BEGIN theme=$oTheme style=$oStyle glass=$oGlass global=$oGlobal pred=$oPred rules=${rules.size}")
            delay(800)
            step("pages") { repeat(10) { for (i in 0..2) { goTab(i); delay(320) } }; "30 switches" }

            // ---- 全页面点击进出：走 MineTab 真实 openPage/goBack 回调 ----
            suspend fun waitNav(target: String?, what: String) {
                var waited = 0
                while (stressNavCurrent != target && waited < 60) { delay(100); waited++ }
                check(stressNavCurrent == target) { "$what 未到位 current=$stressNavCurrent target=$target" }
            }
            suspend fun openMine(page: String) {
                stressNavRequest = page
                waitNav(page, "打开$page")
                delay(650) // 等 380ms 进场动画走完，页面真组合渲染
            }
            suspend fun backMine(target: String?) {
                stressNavRequest = "back"
                waitNav(target, "返回到$target")
                delay(750) // 过 goBack 550ms 防连跳锁，下一次返回才不被吞
            }
            val minePages = listOf("footprints", "rules", "store", "blocklist",
                "appearance", "backup", "sponsor", "update", "about")
            suspend fun tourMinePages(tag: String): String {
                goTab(2); delay(600)
                for (page in minePages) { openMine(page); backMine(null) }
                return "$tag ${minePages.size} pages in/out"
            }
            // ---- 多选胶囊覆盖（2026-12-24）：悬浮底栏时二级页底栏被隐藏，
            // 多选胶囊曾调不出（足迹/规则管理/商店/过滤），人为测试难发现。
            // 悬浮/非悬浮/经典三种底栏模式逐页触发多选，验胶囊注册且容器真可见；
            // 失败逐页收集，一次报清哪些页面调不出，不首错即停。
            suspend fun waitCapsule(prefix: String, floating: Boolean): Boolean {
                var waited = 0
                while (waited < 40) {
                    val visible = if (floating) stressCapsuleBarVisible
                        else stressCapsuleOverlayVisible
                    if (stressCapsuleSignature?.startsWith(prefix) == true && visible) {
                        return true
                    }
                    delay(100); waited++
                }
                return false
            }
            suspend fun capsuleTour(floating: Boolean, classic: Boolean = false): String {
                val failures = mutableListOf<String>()
                setStyle(if (classic) UiStyle.CLASSIC else UiStyle.HYPER)
                setGlass(if (floating) GlassEffect.BLUR else GlassEffect.OFF)
                delay(700)
                // 结果页（一级页）：合成一条结果进结果页再开多选
                try {
                    goTab(0); delay(600)
                    results = listOf(SearchResultUi(
                        "压力测试多选", "magnet:?xt=urn:btih:STRESSSEL",
                        "1GB", "", "stress", "magnet"))
                    searchedKeyword = "压力测试多选"; searched = true
                    delay(700)
                    selectionMode = true
                    if (!waitCapsule("results:", floating)) {
                        failures += "结果(sig=$stressCapsuleSignature " +
                            "bar=$stressCapsuleBarVisible overlay=$stressCapsuleOverlayVisible)"
                    }
                } catch (e: Exception) {
                    failures += "结果(${e.message})"
                } finally {
                    selectionMode = false; selectedUrls = emptySet()
                    delay(300); clearResults()
                }
                // 收藏页（一级页）
                try {
                    goTab(1); delay(600)
                    stressSelectionRequest = "favorites:on"
                    if (!waitCapsule("favorites:", floating)) {
                        failures += "收藏(sig=$stressCapsuleSignature " +
                            "bar=$stressCapsuleBarVisible overlay=$stressCapsuleOverlayVisible)"
                    }
                } catch (e: Exception) {
                    failures += "收藏(${e.message})"
                } finally {
                    stressSelectionRequest = "favorites:off"; delay(300)
                }
                // 我的二级页：足迹/规则管理/规则商店/内容过滤
                val selPages = listOf(
                    Triple("footprints", "footprints", "足迹"),
                    Triple("rules", "manage", "规则管理"),
                    Triple("store", "store", "规则商店"),
                    Triple("blocklist", "blocklist", "内容过滤"),
                )
                for ((page, key, label) in selPages) {
                    try {
                        goTab(2); delay(500)
                        openMine(page)
                        stressSelectionRequest = "$key:on"
                        if (!waitCapsule("$key:", floating)) {
                            failures += "$label(sig=$stressCapsuleSignature " +
                                "bar=$stressCapsuleBarVisible " +
                                "overlay=$stressCapsuleOverlayVisible)"
                        }
                    } catch (e: Exception) {
                        failures += "$label(${e.message})"
                    } finally {
                        stressSelectionRequest = "$key:off"; delay(350)
                        if (stressNavCurrent != null) {
                            try { backMine(null) } catch (e: Exception) { }
                        }
                    }
                }
                goTab(0); delay(500)
                check(failures.isEmpty()) {
                    "多选胶囊调不出 floating=$floating classic=$classic: ${failures.joinToString()}"
                }
                return "6 pages capsule visible floating=$floating classic=$classic"
            }
            if (selectionOnly) {
                step("selectionCapsuleFloating") { capsuleTour(true) }
                step("selectionCapsuleSolid") { capsuleTour(false) }
                step("selectionCapsuleClassic") { capsuleTour(false, classic = true) }
                setStyle(oStyle); setGlass(oGlass)
                keyword = oKeyword; goTab(0); delay(500)
                android.util.Log.i(tag, "DONE pass=$pass fail=$fail selectionOnly")
                return@launch
            }
            // ---- 浏览页新功能（2026-12-27）：切换/加载/筛选/独立页 ----
            suspend fun waitBrowse(what: String) {
                var waited = 0
                while (browseLoading && waited < 900) { delay(100); waited++ }
                check(!browseLoading) { "$what 浏览加载超时" }
            }
            step("browseSwitch") {
                updateBrowseStandalone(false); updateBrowseMode(false); delay(400)
                goTab(1); delay(500)
                updateBrowseMode(true); delay(600)
                waitBrowse("全部")
                check(browseResults.isNotEmpty()) { "浏览无结果 err=$browseError" }
                "browse=${browseResults.size} visibleZH=${browseVisibleResults.size} sources=${browseSources.size}"
            }
            step("browseMenuCloseOnTabSwitch") {
                // 下拉开着切到其他标签再切回，菜单须已收回（2026-12-29）
                updateBrowseStandalone(false); delay(400)
                suspend fun openMenuAndLeave(target: Int) {
                    goTab(1); delay(600)
                    stressBrowseMenuRequest++
                    var waited = 0
                    while (!stressBrowseMenuOpen && waited < 40) { delay(100); waited++ }
                    check(stressBrowseMenuOpen) { "下拉菜单未打开" }
                    goTab(target); delay(800)
                    check(!stressBrowseMenuOpen) { "切到标签$target 后下拉未收回" }
                    goTab(1); delay(600)
                    check(!stressBrowseMenuOpen) { "切回收藏后下拉又出现" }
                }
                openMenuAndLeave(0)
                openMenuAndLeave(2)
                goTab(1); delay(400)
                "menu closed on tab switch both ways"
            }
            step("browseFilters") {
                val total = browseResults.size
                val counts = mutableListOf<String>()
                for (lang in BrowseLanguage.entries) {
                    browseLanguage = lang; delay(250)
                    counts += "${lang.label}=${browseVisibleResults.size}"
                }
                for (kind in BrowseKind.entries) {
                    browseKind = kind; delay(250)
                    counts += "${kind.label}=${browseVisibleResults.size}"
                }
                browseLanguage = BrowseLanguage.ALL; browseKind = BrowseKind.ALL
                browseSource = browseSources.firstOrNull(); delay(250)
                counts += "source=${browseVisibleResults.size}"
                for (sort in SortMode.entries) {
                    browseSort = sort; delay(250)
                }
                clearBrowseFilters(); delay(250)
                check(browseLanguage == BrowseLanguage.ZH && !browseFilterActive) {
                    "清除筛选未回默认汉语"
                }
                "total=$total " + counts.joinToString(" ")
            }
            step("browseTabs") {
                updateBrowseFilter(1); delay(400); waitBrowse("热门")
                val hot = browseResults.size
                updateBrowseFilter(2); delay(400); waitBrowse("最新")
                val latest = browseResults.size
                updateBrowseFilter(0); delay(400); waitBrowse("全部")
                check(hot > 0 && latest > 0 && browseResults.isNotEmpty()) {
                    "热门/最新/全部有空 hot=$hot latest=$latest all=${browseResults.size} err=$browseError"
                }
                "hot=$hot latest=$latest all=${browseResults.size}"
            }
            step("browseStandalone") {
                updateBrowseStandalone(true); delay(700)
                goTab(2); delay(700) // 独立浏览页
                goTab(1); delay(500) // 纯收藏
                goTab(3); delay(600) // 我的
                updateBrowseStandalone(false); delay(700)
                goTab(1); delay(500)
                "standalone on/off tabs ok mode=$browseMode"
            }
            step("homeHistorySwitch") {
                repeat(4) { updateHomeHistoryVisible(it % 2 == 0); delay(200) }
                updateHomeHistoryVisible(oHomeHistory)
                "homeHistory restored=$homeHistoryVisible"
            }
            // 恢复浏览形态原状，后续 tourMinePages 认三标签
            updateBrowseStandalone(false)
            updateBrowseMode(oBrowseMode)
            goTab(0); delay(500)
            step("minePages") { tourMinePages("hyper") }
            step("aboutLicense") {
                goTab(2); delay(500)
                openMine("about")
                openMine("license")
                val total = stressLicenseTotal
                check(total > 0) { "许可条目数为 0" }
                // 2026-12-19 用户定：许可详情只抽测一条，逐条太慢没必要
                run {
                    val i = 0
                    stressNavRequest = "license:$i"
                    var waited = 0
                    while (stressNavCurrent?.startsWith("licenseDetail:") != true && waited < 60) {
                        delay(100); waited++
                    }
                    check(stressNavCurrent?.startsWith("licenseDetail:") == true) {
                        "许可详情 $i 未打开 current=$stressNavCurrent"
                    }
                    delay(600)
                    backMine("license")
                }
                backMine("about")
                backMine(null)
                "license sampled=1/$total"
            }
            step("searchPage") {
                goTab(0); delay(600)
                stressSearchToggle++
                var waited = 0
                while (!stressSearchOpen && waited < 60) { delay(100); waited++ }
                check(stressSearchOpen) { "搜索页未打开" }
                delay(700)
                stressSearchToggle++
                waited = 0
                while (stressSearchOpen && waited < 60) { delay(100); waited++ }
                check(!stressSearchOpen) { "搜索页未关闭" }
                delay(500)
                "search page in/out"
            }
            step("favoritesFootprints") {
                goTab(1); delay(600)
                val favBefore = favorites.size; val fpBefore = footprints.size
                val r = SearchResultUi("压力测试足迹", "magnet:?xt=urn:btih:STRESSFP", "1GB", "", "stress", "magnet")
                toggleFavorite(r); delay(300)
                check(favorites.size == favBefore + 1) { "收藏页加收藏失败" }
                removeFavorite(r.url); delay(300)
                check(favorites.size == favBefore) { "收藏页删收藏失败" }
                addFootprint(r); delay(300)
                check(footprints.size == fpBefore + 1 || footprints.any { it.url == r.url }) { "足迹未记录" }
                removeFootprint(r.url); delay(300)
                check(footprints.none { it.url == r.url }) { "足迹未删除" }
                goTab(0); delay(500)
                "fav/fp add-remove restored"
            }
            step("mirrorToggle") {
                updateMirrorSource(false); delay(250)
                check(!mirrorSourceEnabled) { "镜像源关不掉" }
                updateMirrorSource(true); delay(250)
                check(mirrorSourceEnabled) { "镜像源开不回" }
                if (mirrorSourceEnabled != oMirror) updateMirrorSource(oMirror)
                "mirror off/on restored=$oMirror"
            }
            step("panBrands") {
                val brands = listOf("夸克", "百度", "阿里", "迅雷", "UC", "天翼", "移动", "123")
                for (b in brands) { togglePanBrandHidden(b); delay(120) }
                for (b in brands) { togglePanBrandHidden(b); delay(120) }
                check(hiddenPanBrands == oHiddenBrands) { "品牌筛选未恢复 $hiddenPanBrands vs $oHiddenBrands" }
                "brands=${brands.size} toggle restored"
            }
            step("theme") { repeat(10) { for (m in ThemeMode.entries) { setTheme(m); delay(220) } }; "30" }
            step("style") { repeat(10) { setStyle(UiStyle.CLASSIC); delay(300); setStyle(UiStyle.HYPER); delay(300) }; "20" }
            step("minePagesClassic") { setStyle(UiStyle.CLASSIC); delay(400); val r = tourMinePages("classic"); setStyle(UiStyle.HYPER); delay(400); goTab(0); delay(500); r }
            step("glass") { setStyle(UiStyle.HYPER); repeat(10) { for (g in GlassEffect.entries) { setGlass(g); delay(280) } }; "30" }
            step("glassGlobal") { repeat(20) { updateGlassGlobal(it % 2 == 0); delay(180) }; "20" }
            step("accent") { repeat(3) { for (a in AccentColor.entries) { setAccent(a); delay(200) } }; "24" }
            step("font") { repeat(10) { setFont(AppFont.SYSTEM); delay(220); setFont(AppFont.MISANS); delay(220) }; "20" }
            step("predictive") { repeat(10) { updatePredictiveBack(it % 2 == 0); delay(150) }; "10" }
            step("autoCheck") { repeat(10) { updateAutoCheck(it % 2 == 0); delay(120) }; "10" }
            step("mask") { for (v in listOf(0f, 0.25f, 0.5f, 0.75f, 1f, 0.5f)) { updateBackgroundMask(v); delay(180) }; "6" }
            step("filters") {
                for (s in SortMode.entries) { sortMode = s; delay(120) }
                for (s in SizeFilter.entries) { sizeFilter = s; delay(120) }
                for (s in TimeFilter.entries) { timeFilter = s; delay(120) }
                sortMode = SortMode.DEFAULT; sizeFilter = SizeFilter.ALL; timeFilter = TimeFilter.ALL
                "sort/size/time all"
            }
            step("ruleToggle") {
                val names = rules.take(6).map { it.name }
                for (n in names) { setRuleEnabled(n, false); delay(150) }
                for (n in names) { setRuleEnabled(n, n !in oDisabled); delay(150) }
                "${names.size} rules off/on"
            }
            step("blocklist") {
                repeat(5) { addBlockedWord("stress词$it"); delay(120) }
                repeat(5) { removeBlockedWord("stress词$it"); delay(120) }
                check(blockedWords.none { it.startsWith("stress词") }) { "用户过滤词未删净" }
                "add/remove x5 words=${blockedWords.size}"
            }
            step("builtinFilter") {
                // 内置过滤始终强制生效、无开关：只验词表非空
                check(builtinBlockedWords.isNotEmpty()) { "内置词表为空" }
                "builtin=${builtinBlockedWords.size} always-on"
            }
            step("favorite") {
                // 同磁力不同参数归一认同一条：第二次 toggle 应取消收藏
                val before = favorites.size
                val r = SearchResultUi("压力测试收藏", "magnet:?xt=urn:btih:STRESS&dn=a", "1GB", "", "stress", "magnet")
                val r2 = SearchResultUi("压力测试收藏", "magnet:?xt=urn:btih:stress&dn=b", "1GB", "", "stress", "magnet")
                toggleFavorite(r); delay(250)
                check(favorites.size == before + 1) { "收藏未增加 ${favorites.size} vs $before" }
                toggleFavorite(r2); delay(250)
                check(favorites.size == before) { "归一 URL 未认同一条 ${favorites.size} vs $before" }
                "favorites=${favorites.size}"
            }
            step("selection") { repeat(6) { toggleSelectionMode(); delay(180) }; selectionMode = false; "6" }
            step("selectionCapsuleFloating") { capsuleTour(true) }
            step("selectionCapsuleSolid") { capsuleTour(false) }
            step("selectionCapsuleClassic") {
                val r = capsuleTour(false, classic = true)
                setStyle(oStyle); setGlass(oGlass); delay(400); r
            }
            step("store") { val (list, err) = fetchStore(); "store=${list.size} err=$err" }
            step("delisted") {
                // 已下线提示：刷新后标记只能指向本地已装规则；拉不到清单保留旧标记
                val ok = refreshDelistedRules()
                if (ok) {
                    check(delistedRules.all { name -> rules.any { it.name == name } }) {
                        "已下线标记指向不存在的规则 $delistedRules"
                    }
                } else {
                    check(delistedRules == oDelisted) { "清单拉取失败却改了已下线标记" }
                }
                "refresh=$ok delisted=${delistedRules.size}"
            }
            step("healthUnseal") {
                // 失效解封：新鲜失效标记跳过该规则；7 天过期/版本变化自动解封不跳过。
                // search() 同步算跳过数，立刻 clearResults 取消，不真跑网络搜索。
                val rule = rules.firstOrNull { it.enabledInFile && isRuleEnabled(it.name) }
                    ?: error("无启用规则")
                val now = System.currentTimeMillis()
                val alreadyDead = oHealth[rule.name]?.let {
                    !it.ok && (it.version.isEmpty() || it.version == rule.version) &&
                        now - it.checkedAt <= 7L * 24 * 3600 * 1000
                } == true
                fun skippedWith(h: RuleHealth?): Int {
                    ruleHealth = if (h == null) oHealth else oHealth + (rule.name to h)
                    keyword = "stresshealth"; search()
                    val n = searchSkippedDeadRules
                    clearResults()
                    return n
                }
                try {
                    val base = skippedWith(null)
                    val fresh = skippedWith(RuleHealth(
                        ok = false, error = "stress", checkedAt = now,
                        version = rule.version, failStreak = 2))
                    check(fresh == base + if (alreadyDead) 0 else 1) {
                        "新鲜失效未跳过 base=$base fresh=$fresh"
                    }
                    val expired = skippedWith(RuleHealth(
                        ok = false, error = "stress",
                        checkedAt = now - 8L * 24 * 3600 * 1000,
                        version = rule.version, failStreak = 2))
                    check(expired == base - if (alreadyDead) 1 else 0) {
                        "过期失效未解封 base=$base expired=$expired"
                    }
                    var verInfo = "verSkip"
                    if (rule.version.isNotEmpty()) {
                        val verChanged = skippedWith(RuleHealth(
                            ok = false, error = "stress", checkedAt = now,
                            version = rule.version + "-stress-old", failStreak = 2))
                        check(verChanged == expired) {
                            "版本变化未解封 expired=$expired verChanged=$verChanged"
                        }
                        verInfo = "verChanged=$verChanged"
                    }
                    "rule=${rule.name} base=$base fresh=$fresh expired=$expired $verInfo"
                } finally {
                    ruleHealth = oHealth
                    clearResults()
                    if ("stresshealth" !in oHistory) deleteHistoryItem("stresshealth")
                }
            }
            step("zeroRuleImport") {
                // 零规则导入入口走的导入路径：坏包拒绝、zip 导入合成规则、删净恢复
                val bad = importRuleZip(byteArrayOf(1, 2, 3))
                check(bad.imported == 0) { "坏 zip 竟导入 ${bad.imported} 条" }
                val badYaml = importRule("stress-bad.yaml", "name: [未闭合")
                check(!badYaml.ok) { "坏 yaml 竟导入成功" }
                val yaml = "name: \"压力测试示例规则\"\n" +
                    "type: pan\nversion: \"1\"\nenabled: true\n" +
                    "request:\n  url: \"https://example.com/s?q={keyword}\"\n" +
                    "  method: GET\n  timeout: 5\n" +
                    "parse:\n  list: \"div.result\"\n  fields:\n" +
                    "    title: {select: \"a.t\", attr: text}\n" +
                    "    url: {select: \"a.t\", attr: href}\n"
                val zipBytes = java.io.ByteArrayOutputStream().also { bos ->
                    java.util.zip.ZipOutputStream(bos).use { zip ->
                        zip.putNextEntry(java.util.zip.ZipEntry("rules/pan-stress.yaml"))
                        zip.write(yaml.toByteArray(Charsets.UTF_8))
                        zip.closeEntry()
                    }
                }.toByteArray()
                val before = rules.size
                try {
                    val res = importRuleZip(zipBytes)
                    check(res.imported == 1) { "zip 导入失败 $res" }
                    check(rules.any { it.name == "压力测试示例规则" }) { "导入后规则列表无此规则" }
                    "imported=${res.imported} skipped=${res.skipped} rules $before->${rules.size}"
                } finally {
                    deleteUserRule("压力测试示例规则")
                    check(rules.none { it.name == "压力测试示例规则" }) { "合成规则未删净" }
                }
            }
            step("checkUpdate") {
                checkForUpdate()
                var waited = 0
                val seen = mutableSetOf<String>()
                while (waited < 40) {
                    seen += updateState.javaClass.simpleName
                    if (updateState !is UpdateState.Checking && waited > 0) break
                    delay(500); waited++
                }
                check(updateState !is UpdateState.Checking) { "检查更新超时未结束" }
                check(knownLatest.isNotBlank()) { "knownLatest 为空" }
                "state=$updateState seen=$seen known=$knownLatest waited=${waited * 500}ms"
            }
            step("updateDownloadValidation") {
                // 更新下载校验：非 APK 内容/大小对不上不能算完成，更不能留 Done 旧包
                check(downloadState is DownloadState.Idle) { "下载状态非空闲 $downloadState" }
                startDownload(
                    "https://gitee.com/Maomaokuxs/rulesearch/raw/main/update.json",
                    "RuleSearch-9.9.9-arm64.apk", 999999L, "v9.9.9")
                var waited = 0
                while (downloadState is DownloadState.Downloading && waited < 90) {
                    delay(1000); waited++
                }
                val st = downloadState
                check(st is DownloadState.Error) { "坏包下载未报错 state=$st" }
                // resetUpdateState 只丢弃版本不符的 Done，Error 保留供重试；
                // 测试收尾用 discardDownload 清回 Idle，不留残留状态
                resetUpdateState()
                check(downloadState is DownloadState.Error) {
                    "重置后 Error 应保留供重试 $downloadState"
                }
                discardDownload()
                check(downloadState is DownloadState.Idle) { "清理后下载状态未清 $downloadState" }
                "badApk rejected waited=${waited}s"
            }
            step("search") {
                // 筛选不跨搜索残留：预置筛选，search() 应同步重置
                sizeFilter = SizeFilter.LARGE; timeFilter = TimeFilter.TODAY
                sortMode = SortMode.SIZE_DESC
                keyword = "三体"; search()
                check(sizeFilter == SizeFilter.ALL && timeFilter == TimeFilter.ALL &&
                    sortMode == SortMode.DEFAULT) { "筛选跨搜索残留" }
                check(searchedKeyword == "三体") { "searchedKeyword=$searchedKeyword" }
                var waited = 0
                while (loading && waited < 120) { delay(1000); waited++ }
                val n = results.size
                for (i in tabTitles.indices) { selectTab(i); delay(400) }
                "results=$n tabs=${tabTitles.size} waited=${waited}s err=$error"
            }
            step("searchInterrupt") {
                // 搜索中改词：新搜索打断旧搜索，标题/结果认新词不张冠李戴
                keyword = "三体"; search(); delay(400)
                keyword = "爱盼"; search()
                check(searchedKeyword == "爱盼") { "改词后 searchedKeyword=$searchedKeyword" }
                var waited = 0
                while (loading && waited < 90) { delay(1000); waited++ }
                check(!loading) { "改词后搜索未结束" }
                check(searchedKeyword == "爱盼") { "旧搜索迟到覆盖 searchedKeyword=$searchedKeyword" }
                "results=${results.size} waited=${waited}s failed=$searchFailedRules err=$error"
            }
            step("onlyReachable") { setOnlyReachableFilter(true); delay(1500); setOnlyReachableFilter(false); "on/off" }
            step("resultSheet") {
                if (results.isEmpty()) {
                    "skip no results"
                } else {
                    goTab(0); delay(500)
                    stressSheetRequest = 1; delay(900)
                    stressSheetRequest = 2; delay(700)
                    stressSheetRequest = 0
                    "result sheet open/close results=${results.size}"
                }
            }
            // 先恢复设置再做备份往返，备份里就是用户原设置
            setTheme(oTheme); setStyle(oStyle); setAccent(oAccent); setGlass(oGlass)
            updateGlassGlobal(oGlobal); updatePredictiveBack(oPred); setFont(oFont)
            updateBackgroundMask(oMask); updateAutoCheck(oAuto)
            if (mirrorSourceEnabled != oMirror) updateMirrorSource(oMirror)
            hiddenPanBrands = oHiddenBrands
            ruleHealth = oHealth
            if (onlyReachable != oOnly) setOnlyReachableFilter(oOnly)
            updateBrowseStandalone(oBrowseStandalone)
            updateBrowseMode(oBrowseMode)
            updateHomeHistoryVisible(oHomeHistory)
            step("backupReject") {
                // 备份恢复校验：坏包/版本不兼容拒绝且不伤现有数据
                val rulesBefore = rules.size; val favBefore = favorites.size
                val (ok1, msg1) = importBackupZip(byteArrayOf(1, 2, 3))
                check(!ok1) { "坏备份竟恢复成功" }
                val futureZip = java.io.ByteArrayOutputStream().also { bos ->
                    java.util.zip.ZipOutputStream(bos).use { zip ->
                        zip.putNextEntry(java.util.zip.ZipEntry("backup.json"))
                        zip.write(("{\"app\":\"rulesearch\",\"type\":\"user-backup\"," +
                            "\"version\":999}").toByteArray(Charsets.UTF_8))
                        zip.closeEntry()
                        zip.putNextEntry(java.util.zip.ZipEntry("prefs.json"))
                        zip.write("{}".toByteArray(Charsets.UTF_8))
                        zip.closeEntry()
                    }
                }.toByteArray()
                val (ok2, msg2) = importBackupZip(futureZip)
                check(!ok2) { "未来版本备份竟恢复成功" }
                check(rules.size == rulesBefore && favorites.size == favBefore) {
                    "坏备份伤了现有数据"
                }
                "reject1=$msg1 reject2=$msg2"
            }
            step("backupRoundTrip") {
                val bytes = exportBackupZip()
                val (ok, msg) = importBackupZip(bytes)
                check(ok) { "备份往返失败 $msg" }
                "bytes=${bytes.size} import=$ok $msg"
            }
            step("zipBombAndIntranet") {
                // 恶意压缩包：单条解压 65MB 超备份上限，先查后解整包拒绝
                val bomb = java.io.ByteArrayOutputStream().also { bos ->
                    java.util.zip.ZipOutputStream(bos).use { zip ->
                        zip.putNextEntry(java.util.zip.ZipEntry("background/background.jpg"))
                        val chunk = ByteArray(1024 * 1024)
                        repeat(65) { zip.write(chunk) }
                        zip.closeEntry()
                    }
                }.toByteArray()
                val (okB, msgB) = importBackupZip(bomb)
                check(!okB && msgB.contains("过大")) { "压缩包炸弹未拒绝 ok=$okB msg=$msgB" }
                // 规则包总量超 20MB 同样整包拒绝
                val ruleBomb = java.io.ByteArrayOutputStream().also { bos ->
                    java.util.zip.ZipOutputStream(bos).use { zip ->
                        zip.putNextEntry(java.util.zip.ZipEntry("rules/big.yaml"))
                        val chunk = ByteArray(1024 * 1024)
                        repeat(21) { zip.write(chunk) }
                        zip.closeEntry()
                    }
                }.toByteArray()
                val rb = importRuleZip(ruleBomb)
                check(rb.imported == 0 && rb.message.contains("过大")) {
                    "规则包炸弹未拒绝 ${rb.message}"
                }
                // 内网拦截：直写私网/回环/混淆整数 IP 不发请求按失效
                val lan = checkLink("http://192.168.1.1/")
                val loop = checkLink("http://127.0.0.1:9/")
                val obfuscated = checkLink("http://2130706433/")
                check(lan == LinkStatus.Unreachable) { "私网未拦截 $lan" }
                check(loop == LinkStatus.Unreachable) { "回环未拦截 $loop" }
                check(obfuscated == LinkStatus.Unreachable) { "混淆IP未拦截 $obfuscated" }
                "bomb=${bomb.size} msg=$msgB rule=${rb.message} lan=$lan loop=$loop obf=$obfuscated"
            }
            // 恢复搜索痕迹：清结果、删测试历史、还原关键词与页面
            clearResults()
            for (kw in listOf("三体", "爱盼")) if (kw !in oHistory) deleteHistoryItem(kw)
            keyword = oKeyword
            goTab(0)
            delay(500)
            android.util.Log.i(tag, "DONE pass=$pass fail=$fail theme=$themeMode style=$uiStyle glass=$glassEffect")
        }
    }

'''


def run(cmd, **kw):
    print("+", " ".join(str(c) for c in cmd), flush=True)
    return subprocess.run(cmd, text=True, errors="replace", capture_output=True, **kw)


def adb(*args, timeout=120):
    return run(["adb", "-s", DEVICE, *args], timeout=timeout)


def build():
    r = run([str(GRADLE), "app:assembleRelease", "--no-daemon"],
            cwd=ROOT / "android", timeout=900)
    print(r.stdout[-2000:])
    if r.returncode != 0:
        print(r.stderr[-3000:])
        raise SystemExit("构建失败")
    assert APK.exists(), "APK 不存在"


def install():
    r = adb("install", "-r", str(APK), timeout=300)
    print(r.stdout, r.stderr)
    assert "Success" in r.stdout, "装机失败"


def patch_in():
    vm = VM.read_text()
    assert "runStressTest" not in vm, "钩子已存在，先撤掉"
    vm = vm.replace("import kotlinx.coroutines.launch\n",
                    "import kotlinx.coroutines.delay\nimport kotlinx.coroutines.launch\n", 1)
    anchor = "    fun selectTab(i: Int) {"
    assert anchor in vm
    VM.write_text(vm.replace(anchor, HARNESS + anchor, 1))

    ar = APP_ROOT.read_text()
    ar = ar.replace("    autoOpenDialog: Boolean = false,\n)",
                    "    autoOpenDialog: Boolean = false,\n    stressTest: Boolean = false,\n"
                    "    stressSelectionOnly: Boolean = false,\n)", 1)
    anchor2 = "    // 启动时静默自动检查更新"
    assert anchor2 in ar
    ar = ar.replace(anchor2,
                    "    LaunchedEffect(stressTest) {\n"
                    "        if (stressTest) vm.runStressTest({ goTab(it) }, stressSelectionOnly)\n"
                    "    }\n\n" + anchor2, 1)
    # 多选胶囊可见性回写：把两个 AnimatedVisibility 的 visible 提成变量，
    # 钩子回写的就是实际用的值，公式改坏时测试能抓到（不是复制一份公式）
    anchor_bar = "            AnimatedVisibility(\n                // 二级页隐藏底栏"
    assert anchor_bar in ar
    ar = ar.replace(anchor_bar,
                    "            // 压力测试钩子（临时打入，测完撤掉）：胶囊可见性回写 VM\n"
                    "            val stressBarVisible = !mineSecondaryOpen ||\n"
                    "                (floatingBar && capsuleState.selection != null)\n"
                    "            val stressOverlayVisible = !floatingBar &&\n"
                    "                capsuleState.selection != null\n"
                    "            SideEffect {\n"
                    "                vm.stressCapsuleSignature = capsuleState.selection?.signature\n"
                    "                vm.stressCapsuleBarVisible = stressBarVisible\n"
                    "                vm.stressCapsuleOverlayVisible = stressOverlayVisible\n"
                    "            }\n" + anchor_bar, 1)
    vis_bar = ("                visible = !mineSecondaryOpen ||\n"
               "                    (floatingBar && capsuleState.selection != null),")
    assert vis_bar in ar
    ar = ar.replace(vis_bar, "                visible = stressBarVisible,", 1)
    vis_overlay = "                visible = !floatingBar && capsuleState.selection != null,"
    assert vis_overlay in ar
    ar = ar.replace(vis_overlay, "                visible = stressOverlayVisible,", 1)
    APP_ROOT.write_text(ar)

    # 各页多选触发钩子：页面本地多选 state 由 VM request 驱动
    for path, (key, var) in SELECTION_HOOKS.items():
        text = path.read_text()
        anchor_sel = "    RegisterCapsuleSelection(\n"
        assert anchor_sel in text, f"{path.name} 无 RegisterCapsuleSelection"
        hook = (
            "    // 压力测试钩子（tools/stress_test.py 临时打入，测完撤掉）\n"
            "    androidx.compose.runtime.LaunchedEffect(vm.stressSelectionRequest) {\n"
            "        val req = vm.stressSelectionRequest\n"
            f'        if (req != null && req.startsWith("{key}:")) {{\n'
            f'            {var} = req.endsWith(":on")\n'
            "        }\n"
            "    }\n"
        )
        if key == "favorites":
            hook += (
                "    // 压力测试钩子（tools/stress_test.py 临时打入，测完撤掉）\n"
                "    androidx.compose.runtime.LaunchedEffect(vm.stressBrowseMenuRequest) {\n"
                "        if (vm.stressBrowseMenuRequest > 0 && browsePage == null) {\n"
                "            menuOpen = true\n"
                "        }\n"
                "    }\n"
                "    if (browsePage == null) {\n"
                "        androidx.compose.runtime.SideEffect {\n"
                "            vm.stressBrowseMenuOpen = menuOpen\n"
                "        }\n"
                "    }\n"
            )
        path.write_text(text.replace(anchor_sel, hook + anchor_sel, 1))

    mine = MINE.read_text()
    anchor_m = "    // 预测性返回预览时下层页面只作背景"
    assert anchor_m in mine
    mine_hook = """    // 压力测试钩子（tools/stress_test.py 临时打入，测完撤掉）
    LaunchedEffect(page, selectedLicense) {
        vm.stressLicenseTotal = licenseEntries().size
        vm.stressNavCurrent = selectedLicense?.let { "licenseDetail:" + it.name } ?: page
    }
    LaunchedEffect(vm.stressNavRequest) {
        val req = vm.stressNavRequest ?: return@LaunchedEffect
        vm.stressNavRequest = null
        when {
            req == "back" -> goBack()
            req.startsWith("license:") -> {
                val e = licenseEntries().getOrNull(req.removePrefix("license:").toIntOrNull() ?: -1)
                if (e != null) {
                    detailEnterJob?.cancel(); onTransitionChange(true)
                    detailEnter = 0f; selectedLicense = e
                }
            }
            else -> openPage(req)
        }
    }

"""
    MINE.write_text(mine.replace(anchor_m, mine_hook + anchor_m, 1))

    st = SEARCH_TAB.read_text()
    anchor_s = "    // 结果页按返回：回到首页"
    assert anchor_s in st
    st_hook = """    // 压力测试钩子（tools/stress_test.py 临时打入，测完撤掉）
    LaunchedEffect(vm.stressSearchToggle) {
        if (vm.stressSearchToggle > 0) {
            searchPageOpen = !searchPageOpen
            onSearchPageChange(searchPageOpen)
            vm.stressSearchOpen = searchPageOpen
        }
    }
    LaunchedEffect(vm.stressSheetRequest) {
        when (vm.stressSheetRequest) {
            1 -> selectedResult = vm.currentTabResults.firstOrNull() ?: vm.results.firstOrNull()
            2 -> selectedResult = null
        }
    }

"""
    SEARCH_TAB.write_text(st.replace(anchor_s, st_hook + anchor_s, 1))

    ma = MAIN.read_text()
    anchor3 = "autoOpenDialog = deepLinkOpenDialog," 
    assert anchor3 in ma
    ma = ma.replace(anchor3, anchor3 +
                    '\n                    stressTest = intent?.data?.getQueryParameter("stress") in listOf("1", "2"),' +
                    '\n                    stressSelectionOnly = intent?.data?.getQueryParameter("stress") == "2",', 1)
    # 息屏时动画帧时钟停、进出动画走不完：钩子版亮屏+常亮，干净包恢复后无此标志
    anchor4 = "        super.onCreate(savedInstanceState)\n"
    assert anchor4 in ma
    ma = ma.replace(anchor4, anchor4 +
                    "        setTurnScreenOn(true); setShowWhenLocked(true)\n" +
                    "        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or\n" +
                    "            android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)\n", 1)
    MAIN.write_text(ma)


def main():
    stamp = datetime.now().strftime("%Y%m%d_%H%M%S")
    backup = Path.home() / "backup" / f"{stamp}_压力测试钩子"
    for f in HOOK_FILES:
        dest = backup / f.relative_to(Path.home())
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(f, dest)
    print("备份:", backup)

    dev = adb("get-state")
    assert "device" in dev.stdout, f"设备 {DEVICE} 不在线"

    stress_fail = None
    try:
        patch_in()
        build()
        install()
        # 防息屏冻结动画帧时钟：goBack 退出动画靠帧时钟，息屏时 animate
        # 永不完成、minePages 卡死（2026-12-23 实证耗满 900s 超时）
        adb("shell", "svc", "power", "stayon", "true")
        adb("logcat", "-c")
        adb("shell", "am", "force-stop", PKG)
        time.sleep(1)
        r = adb("shell", "am", "start", "-a", "android.intent.action.VIEW",
                "-d", "rulesearch://search?stress=2" if SELECTION_ONLY
                else "rulesearch://search?stress=1")
        print(r.stdout, r.stderr)
        deadline = time.time() + 900
        done = ""
        while time.time() < deadline:
            time.sleep(10)
            out = adb("logcat", "-d", "-s", "RSSTRESS").stdout
            if "DONE" in out:
                done = out
                break
            pid = adb("shell", "pidof", PKG).stdout.strip()
            steps = [l for l in out.splitlines() if "STEP" in l]
            print("...等待中 pid=", pid, steps[-1] if steps else "", flush=True)
            if not pid:
                done = out + "\n进程已退出（疑似崩溃）"
                break
        print("===== RSSTRESS 日志 =====")
        print(done or adb("logcat", "-d", "-s", "RSSTRESS").stdout)
        import re
        m = re.search(r"DONE pass=(\d+) fail=(\d+)", done)
        stress_fail = int(m.group(2)) if m else -1
        print(f"压力测试结果 pass/fail 解析: fail={stress_fail}")
        crash = adb("logcat", "-d", "-s", "AndroidRuntime").stdout
        for line in crash.splitlines():
            if "FATAL EXCEPTION" in line or "AndroidRuntime" in line and PKG in line:
                print("CRASH:", line)
        print("gfxinfo:")
        print(adb("shell", "dumpsys", "gfxinfo", PKG).stdout[:1500])
        print("meminfo:")
        print(adb("shell", "dumpsys", "meminfo", PKG).stdout[:800])
    finally:
        # 撤钩子、装回干净包（数据保留，设置已由钩子恢复）
        for f in HOOK_FILES:
            shutil.copy2(backup / f.relative_to(Path.home()), f)
        print("钩子已撤，重建干净包...")
        build()
        install()
        adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity")
        adb("shell", "svc", "power", "stayon", "false")
        print("干净包已装回")
        ver = adb("shell", "dumpsys", "package", PKG).stdout
        for line in ver.splitlines():
            if "versionName" in line or "versionCode" in line:
                print("干净包版本:", line.strip())
    if stress_fail:
        raise SystemExit(f"压力测试未全过 fail={stress_fail}")


if __name__ == "__main__":
    main()
