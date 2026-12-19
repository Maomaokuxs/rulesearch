#!/usr/bin/env python3
"""RuleSearch UI 防反复静态审核（本地跑，不进正式版逻辑）。

定位：约束文件管「为什么/口径」，本脚本管「代码里还在不在」。
每修一个 UI 反复问题，就在这里加一条不变量检查；装机前跑一遍，
全过才装。动画手感/闪烁这类运行时现象脚本测不了，仍靠真机亲手测，
脚本只挡已定口径被无意改回去（锁被删、样式回退、文案改名等）。

用法：python3 tools/ui_audit.py   退出码 0=全过，1=有回归
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
UI = ROOT / "android/app/src/main/java/com/rulesearch/app/ui"

failures = []


def check(name, ok, hint=""):
    print(("PASS " if ok else "FAIL ") + name + ("" if ok else f"  <- {hint}"))
    if not ok:
        failures.append(name)


def read(rel):
    p = UI / rel
    return p.read_text() if p.exists() else ""


app = read("AppRoot.kt")
mine = read("MineScreen.kt")
search = read("SearchTab.kt")

# 1. 二级页锁一级 Pager（2026-12-19：子菜单横滑穿透到收藏/搜索）
check("pager-lock-state", "minePagerLocked" in app and "searchPageOpen" in app,
      "AppRoot 缺二级页锁状态")
m = re.search(r"userScrollEnabled\s*=(.*?)\n\s*modifier", app, re.S)
check("pager-scroll-gated", bool(m) and "secondaryLocked" in m.group(1),
      "HorizontalPager userScrollEnabled 未含 secondaryLocked")
check("gotab-guard", "if (minePagerLocked || searchPageOpen) return" in app,
      "goTab 缺二级页守卫，退出动画中途点底栏可切页")
check("backhandler-gate", "!minePagerLocked && !searchPageOpen" in app,
      "AppRoot BackHandler 未被二级页门控")
check("mine-lock-callback", "onPagerLockChange(true)" in mine,
      "MineTab 进二级页未上锁")
check("search-lock-callback", "onSearchPageChange(true)" in search,
      "SearchTab 打开搜索页未上报锁定")

# 2. 图标名统一颜色名（2026-12-19）
labels = re.findall(r'AppIconOption\("[^"]+",\s*"([^"]+)"', mine)
bad = [x for x in labels if any(c in x for c in "腿拼")]
check("icon-color-names", len(labels) == 9 and not bad,
      f"图标名应 9 个纯颜色名，现 {labels}")

# 3. 自下而上弹窗底部不加模糊（2026-12-19）
for rel in ["ResultSheet.kt", "sheets/FilterSheet.kt"]:
    check(f"sheet-no-blur:{rel}", ".blur(" not in read(rel),
          f"{rel} 出现 blur，底部弹窗不加模糊")

# 4. 结果状态行 0.2.1 格式（2026-12-19 改定：显示，不带失败/跳过/过滤）
results = read("screens/ResultsScreen.kt") + read("SearchTab.kt") + app
vm = (ROOT / "android/app/src/main/java/com/rulesearch/app/SearchViewModel.kt").read_text()
allkt = results + mine + vm
check("status-line-format", "正在搜索" in allkt and "个来源" in allkt,
      "状态行文案缺失，应为 0.2.1 格式")


# 5. 商店错误只页面显示、镜像源开关默认启用（2026-12-19）
store = read("RuleStoreScreen.kt")
bridge = (ROOT / "android/app/src/python-src/engine_bridge.py").read_text()
check("store-no-clash-hint", "Clash" not in bridge and "请检查网络后重试" in bridge,
      "商店网络错误不应提 Clash 代理，只说请检查网络后重试")
check("store-error-page-only", "toast(err)" not in store and "pageError" in store,
      "商店加载错误不应弹底部气泡，只页面显示")
check("mirror-switch-default-on",
      "mirror_source_enabled" in vm and "KEY_MIRROR_SOURCE, true" in vm
      and "vm.mirrorSourceEnabled" in store,
      "镜像源开关缺失或默认未启用")

# 6. 切页不冻结采样（2026-12-19：液态点标签胶囊闪烁、高斯收藏→
# 我的透明度跳变，均为切页冻结换材质；仅搜索 loading 冻结）
check("tab-no-freeze",
      "val samplingFrozen = vm.loading\n" in app
      and "pageAlpha < 0.99f" not in app
      and "glassFrozen = samplingFrozen" in app
      and "frozen = samplingFrozen" in app,
      "切页冻结口径被改回，液态闪烁/高斯透明度跳变会复发")

# 7. 悬浮/贴底切换不闪（2026-12-19：启动/直接切换整条底栏闪烁；
# inset 动画过渡、胶囊材质垫层盖采样首帧、标签错峰只多选返回播）
check("floating-bar-no-flicker",
      "floatingInset" in app and "solidInset" in app
      and "underlayAlpha" in app
      and "capsuleStaggerIn(i, hadSelection)" in app,
      "悬浮底栏防闪口径被改回（inset 瞬跳/无垫层/错峰重播）")

print()
if failures:
    print(f"UI 审核未过：{len(failures)} 项 {failures}")
    sys.exit(1)
print("UI 审核全过")
