#!/usr/bin/env python3
"""RuleSearch 压力测试（可复用）。

原理：HyperOS 拒绝 adb 点按注入，改走 VM 钩子——临时把压力钩子打进
SearchViewModel/AppRoot/MainActivity，构建装机后用深链
rulesearch://search?stress=1 触发，钩子在应用内循环切换全部设置、
页面与功能并打 RSSTRESS 日志，结束恢复用户原设置；脚本随后撤钩子、
重建干净包装回。钩子不进正式版。

用法：python3 tools/stress_test.py [adb序列号]
默认设备 cdc76580（小米15）；K60 传 CERKPF4LQSTGQCXS。
覆盖：页面/设置循环、已下线提示、失效解封（过期/版本变化）、
备份恢复（坏包拒绝+往返）、更新下载校验、搜索改词打断、
零规则导入入口的导入路径、内置过滤词开关等新逻辑。
"""
import os
import shutil
import subprocess
import sys
import time
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEVICE = sys.argv[1] if len(sys.argv) > 1 else "cdc76580"
PKG = "com.rulesearch.app"
VM = ROOT / "android/app/src/main/java/com/rulesearch/app/SearchViewModel.kt"
APP_ROOT = ROOT / "android/app/src/main/java/com/rulesearch/app/ui/AppRoot.kt"
MAIN = ROOT / "android/app/src/main/java/com/rulesearch/app/MainActivity.kt"
APK = ROOT / "android/app/build/outputs/apk/release/app-release.apk"
GRADLE = Path.home() / "tools/gradle-9.8.0/bin/gradle"

HARNESS = r'''
    // ===== 压力测试钩子（tools/stress_test.py 临时打入，测完撤掉，不进正式版）=====
    fun runStressTest(goTab: (Int) -> Unit) {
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
            val oDisabled = disabledRules; val oBuiltin = builtinFilterEnabled
            val oHealth = ruleHealth; val oDelisted = delistedRules
            android.util.Log.i(tag, "BEGIN theme=$oTheme style=$oStyle glass=$oGlass global=$oGlobal pred=$oPred rules=${rules.size}")
            delay(800)
            step("pages") { repeat(10) { for (i in 0..2) { goTab(i); delay(320) } }; "30 switches" }
            step("theme") { repeat(10) { for (m in ThemeMode.entries) { setTheme(m); delay(220) } }; "30" }
            step("style") { repeat(10) { setStyle(UiStyle.CLASSIC); delay(300); setStyle(UiStyle.HYPER); delay(300) }; "20" }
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
                // 内置过滤词可见（只读列表）+ 可整体开关，结束恢复原开关
                check(builtinBlockedWords.isNotEmpty()) { "内置词表为空" }
                updateBuiltinFilterEnabled(!oBuiltin); delay(200)
                check(builtinFilterEnabled == !oBuiltin) { "内置过滤开关未翻转" }
                updateBuiltinFilterEnabled(oBuiltin); delay(200)
                check(builtinFilterEnabled == oBuiltin) { "内置过滤开关未恢复" }
                "builtin=${builtinBlockedWords.size} enabled=$builtinFilterEnabled"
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
            // 先恢复设置再做备份往返，备份里就是用户原设置
            setTheme(oTheme); setStyle(oStyle); setAccent(oAccent); setGlass(oGlass)
            updateGlassGlobal(oGlobal); updatePredictiveBack(oPred); setFont(oFont)
            updateBackgroundMask(oMask); updateAutoCheck(oAuto)
            updateBuiltinFilterEnabled(oBuiltin); ruleHealth = oHealth
            if (onlyReachable != oOnly) setOnlyReachableFilter(oOnly)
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
    ar = ar.replace("    onClipboardConsumed: () -> Unit = {},\n)",
                    "    onClipboardConsumed: () -> Unit = {},\n    stressTest: Boolean = false,\n)", 1)
    anchor2 = "    // 启动时静默自动检查更新"
    assert anchor2 in ar
    ar = ar.replace(anchor2,
                    "    LaunchedEffect(stressTest) { if (stressTest) vm.runStressTest { goTab(it) } }\n\n" + anchor2, 1)
    APP_ROOT.write_text(ar)

    ma = MAIN.read_text()
    anchor3 = "autoOpenDialog = deepLinkOpenDialog," 
    assert anchor3 in ma
    ma = ma.replace(anchor3, anchor3 +
                    '\n                    stressTest = intent?.data?.getQueryParameter("stress") == "1",', 1)
    MAIN.write_text(ma)


def main():
    stamp = datetime.now().strftime("%Y%m%d_%H%M%S")
    backup = Path.home() / "backup" / f"{stamp}_压力测试钩子"
    for f in (VM, APP_ROOT, MAIN):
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
        adb("logcat", "-c")
        adb("shell", "am", "force-stop", PKG)
        time.sleep(1)
        r = adb("shell", "am", "start", "-a", "android.intent.action.VIEW",
                "-d", "rulesearch://search?stress=1")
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
            print("...等待中 pid=", pid, flush=True)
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
        for f in (VM, APP_ROOT, MAIN):
            shutil.copy2(backup / f.relative_to(Path.home()), f)
        print("钩子已撤，重建干净包...")
        build()
        install()
        adb("shell", "am", "start", "-n", f"{PKG}/.MainActivity")
        print("干净包已装回")
        ver = adb("shell", "dumpsys", "package", PKG).stdout
        for line in ver.splitlines():
            if "versionName" in line or "versionCode" in line:
                print("干净包版本:", line.strip())
    if stress_fail:
        raise SystemExit(f"压力测试未全过 fail={stress_fail}")


if __name__ == "__main__":
    main()
