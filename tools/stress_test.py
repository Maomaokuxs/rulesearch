#!/usr/bin/env python3
"""RuleSearch 压力测试（可复用）。

原理：HyperOS 拒绝 adb 点按注入，改走 VM 钩子——临时把压力钩子打进
SearchViewModel/AppRoot/MainActivity，构建装机后用深链
rulesearch://search?stress=1 触发，钩子在应用内循环切换全部设置、
页面与功能并打 RSSTRESS 日志，结束恢复用户原设置；脚本随后撤钩子、
重建干净包装回。钩子不进正式版。

用法：python3 tools/stress_test.py [adb序列号]
默认设备 <device>（目标设备）。目标设备 不要用这个脚本跑（用户定）。
"""
import os
import shutil
import subprocess
import sys
import time
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEVICE = sys.argv[1] if len(sys.argv) > 1 else "<device>"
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
            val oDisabled = disabledRules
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
                "add/remove x5 words=${blockedWords.size}"
            }
            step("favorite") {
                val r = SearchResultUi("压力测试收藏", "magnet:?xt=urn:btih:STRESS", "1GB", "", "stress", "magnet")
                toggleFavorite(r); delay(250); toggleFavorite(r); delay(250)
                "favorites=${favorites.size}"
            }
            step("selection") { repeat(6) { toggleSelectionMode(); delay(180) }; selectionMode = false; "6" }
            step("store") { val (list, err) = fetchStore(); "store=${list.size} err=$err" }
            step("checkUpdate") { checkForUpdate(); delay(6000); "state=$updateState known=$knownLatest" }
            step("search") {
                keyword = "三体"; search()
                var waited = 0
                while (loading && waited < 120) { delay(1000); waited++ }
                val n = results.size
                for (i in tabTitles.indices) { selectTab(i); delay(400) }
                "results=$n tabs=${tabTitles.size} waited=${waited}s err=$error"
            }
            step("search2") {
                keyword = "爱盼"; search()
                var waited = 0
                while (loading && waited < 90) { delay(1000); waited++ }
                "results=${results.size} waited=${waited}s err=$error"
            }
            step("onlyReachable") { setOnlyReachableFilter(true); delay(1500); setOnlyReachableFilter(false); "on/off" }
            // 先恢复设置再做备份往返，备份里就是用户原设置
            setTheme(oTheme); setStyle(oStyle); setAccent(oAccent); setGlass(oGlass)
            updateGlassGlobal(oGlobal); updatePredictiveBack(oPred); setFont(oFont)
            updateBackgroundMask(oMask); updateAutoCheck(oAuto)
            if (onlyReachable != oOnly) setOnlyReachableFilter(oOnly)
            step("backupRoundTrip") {
                val bytes = exportBackupZip()
                val (ok, msg) = importBackupZip(bytes)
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
    anchor3 = 'autoOpenDialog = intent?.data?.getQueryParameter("opendialog") == "1",'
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
        deadline = time.time() + 600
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


if __name__ == "__main__":
    main()
