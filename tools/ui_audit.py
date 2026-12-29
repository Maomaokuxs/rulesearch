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
search = read("SearchTab.kt")
mine = read("MineScreen.kt")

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

# 2b. 图标字形占高与清聆一致（2026-12-27）：清聆字形高占图标 72.7%，
# 自适应可见区 72dp 内同占比 -> 108 画布内高 52.33dp，路径高 42 * 1.246。
# 九款配色 + 默认前景同一缩放/居中，只缩放不改色形。
_fg = sorted((ROOT / "android/app/src/main/res/drawable").glob("ic_launcher*_foreground.xml"))
_transforms = [re.findall(r'android:(?:scaleX|scaleY|translateX|translateY)="([\d.]+)"', f.read_text()) for f in _fg]
check("icon-glyph-scale", len(_fg) == 10 and all(
    tr == ["1.246", "1.246", "17.87", "15.37"] for tr in _transforms),
    f"图标前景缩放应 10 份统一 1.246 居中，现 {_transforms}")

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

# 8. 更新下载自动切镜像（2026-12-19 实证：主源慢速滴流不报错，
# 只等报错切源永远切不过去；须有速度看门狗，自动档失败/过慢切镜像）
check("update-download-mirror-switch",
      "本源过慢，切换下一源" in vm
      and "UpdateSourceMode.MIRROR_ONLY" in vm
      and "download.source" in mine,
      "更新下载缺速度看门狗/更新源模式门控/源显示，切镜像会复发")

# 9. 更新源下拉两档（2026-12-19 用户定：自动=GitHub 为主慢切镜像 /
# 仅镜像源，没有仅 GitHub 档；商店开关只管规则，两者互相独立）
check("update-source-dropdown",
      "update_source_mode" in vm
      and '"自动"' in vm and '"仅镜像源"' in vm
      and "vm.updateSourceMode" in mine
      and "WindowDropdownPreference" in mine
      and "updateSourceMode" not in store
      and "规则镜像源" in store
      and "已关闭，只走 GitHub 主源" not in mine,
      "更新源不是自动/仅镜像源下拉两档，或商店开关仍管更新")

# 10. 涟漪覆盖整行整卡（2026-12-23 用户定：点击动画须铺满整行/整卡，
# padding 必须在 clickable 后；外层卡片内缩不能包住可点行；
# 横条开关整行可点切换）
mmr = mine[mine.find("private fun MineMenuRow"):mine.find("private fun HyperGroupCard")]
check("ripple-mine-menu-row",
      mmr.find(".clickable(onClick = onClick)") != -1
      and mmr.find(".clickable(onClick = onClick)")
      < mmr.find(".padding(horizontal = 16.dp, vertical = 12.dp)"),
      "MineMenuRow padding 在 clickable 前，涟漪四边内缩")
check("ripple-appearance-rows",
      "insideMargin = PaddingValues(horizontal = 16.dp, vertical = 16.dp)" in mine
      and "Box(modifier = Modifier.padding(horizontal = 16.dp))" not in mine
      and ".padding(horizontal = 18.dp, vertical = 14.dp)" in mine
      and ".padding(start = 58.dp, end = 18.dp)" in mine,
      "外观深浅模式/背景图行被外层卡片内缩，涟漪到不了卡边")
check("ripple-card-first-last",
      ".padding(vertical = 6.dp)" not in mine
      and "isFirst = index == 0" in mine
      and "isLast = index == changelog.lastIndex" in mine
      and ".padding(vertical = 4.dp)" not in read("SettingsScreen.kt")
      and "i == userWords.lastIndex" in read("SettingsScreen.kt"),
      "更新日志卡/过滤词卡首末行被卡片上下内缩，涟漪离卡边")
check("ripple-switch-rows-whole-row",
      ".clickable { vm.updateAutoCheck(!vm.autoCheckUpdate) }" in mine
      and ".clickable { vm.updateMirrorSource(!vm.mirrorSourceEnabled) }" in store
      and ".clickable { vm.setOnlyReachableFilter(!vm.onlyReachable) }"
      in read("sheets/FilterSheet.kt")
      and ".clickable { onToggle(!enabled) }" in read("ManageScreen.kt"),
      "开关行未整行可点（自动检查/镜像源/仅看有效/规则详情头部）")

check("ripple-icon-circle",
      ".clip(CircleShape)\n                        .clickable { onFunnelClick() }"
      in read("components/SearchBar.kt")
      and ".clip(CircleShape)\n                                        .clickable { doSearch(h) }"
      in read("screens/SearchPage.kt")
      and ".clip(CircleShape)\n                            .clickable { onDelete(h) }"
      in read("screens/HomeScreen.kt"),
      "图标涟漪未圆形裁剪（漏斗/历史箭头/历史删除角标）")

# 11. 冷启动静默复查失效规则（2026-12-23 用户定：只查失效的、测通解封、
# 测不通保持原样不新标记、搜索时让路；防一次误检长期跳过可用规则）
check("silent-recheck-dead-rules",
      "silentRecheckDeadRules()" in vm
      and "rules.filter { isDeadMarked(it) }" in vm
      and "while (loading || testingAllRules) delay(300)" in vm
      and "if (r != null && r.error == null)" in vm,
      "冷启动静默复查失效规则口径被改回（只查失效/测通才解封/搜索让路）")

# 12. 高斯悬浮底栏描边（2026-12-23 试样式：0.5dp 半透明描边深浅
# 自动反色+轻柔阴影，只动高斯，液态保持 1dp 高光描边）
check("gaussian-bar-border",
      "width = 0.5.dp" in app
      and "Color.Black.copy(alpha = 0.14f)" in app
      and "Color.White.copy(alpha = 0.22f)" in app,
      "高斯底栏 0.5dp 反色描边被改回，边缘不明确会复发")

# 13. 兰花底栏生长动画（2026-12-23 用户定：120 帧只抠花枝 WebP、
# 连点同一底栏按钮 5 次生长、开满后连点 5 次倒放消失、悬浮弧线/贴底直线基线）
orchid = read("OrchidBar.kt")
orchid_frames = list(
    (ROOT / "android/app/src/main/assets/orchid").glob("frame_*.webp"))
check("orchid-bottom-bar",
      "OrchidBarFrame" in app and "registerTabClick" in app
      and "tabClickStreak >= 5" in app
      and "ORCHID_FRAME_COUNT = 120" in orchid
      and "drawBitmapMesh" in orchid
      and len(orchid_frames) == 120,
      "兰花底栏口径被改回（120帧/连点5次开关/弧线直线基线）")

hat = read("ChristmasHat.kt")
check("christmas-hat-title",
      "dayOfMonth in 24..26" in hat and "ChristmasTitle" in mine,
      "圣诞帽日期门控或标题接入被改")

check("newyear-lantern-title",
      "monthValue == 1 && today.dayOfMonth in 1..3" in hat
      and "isNewYearSeason()" in hat,
      "元旦灯笼日期门控（1月1-3日）被改")

check("landscape-side-nav",
      "LocalLandscape" in app and "ClassicSideRail" in app
      and "vertical = landscape" in app,
      "横屏侧边导航被改回")

# 14. 多选胶囊两种底栏模式全界面可调出（2026-12-24 紧急修复：
# 悬浮模式二级页底栏隐藏曾挡住足迹/管理/商店/过滤多选；
# 非悬浮模式走独立覆盖层。）
check("selection-capsule-all-modes",
      "(floatingBar && capsuleState.selection != null)" in app
      and "visible = !floatingBar && capsuleState.selection != null" in app,
      "多选胶囊可见性门控被改回，二级页多选会调不出")

# 15. 点检查更新同时刷新更新日志（2026-12-24 用户定：日志有缓存时
# loadChangelog 直接返回，镜像新同步的日志刷不出来；须 force 刷新，
# 刷新失败保留旧列表）
check("check-update-refreshes-changelog",
      "fun loadChangelog(force: Boolean = false)" in vm
      and "if (!force && changelog != null) return" in vm
      and "loadChangelog(force = true)" in vm
      and "vm.changelogLoading && changelog == null" in mine,
      "检查更新未强制刷新更新日志，或刷新会清掉旧列表")

# 16. 构建编号与公告防反复（2026-12-24 用户定：构建埋 git 短号精准锁定
# 坏包，关于页不显示构建号只内部用；公告看过一次不再弹、过期/不适用/解析失败静默、底部小卡不挡操作）
gradle = (ROOT / "android/app/build.gradle.kts").read_text()
check("build-id-announcement",
      '"BUILD_ID"' in gradle and "rev-parse" in gradle
      and "BuildConfig.BUILD_ID" in vm and "BUILD_ID" not in mine
      and "checkAnnouncementOnStartup" in vm
      and "KEY_ANNOUNCEMENT_SEEN" in vm
      and "announcement.json" in vm
      and "vm.announcement" in app
      and "announcementReinstall" in app,
      "构建编号或公告防反复口径被改回")

check("announcement-spec",
      "AnnouncementType" in vm and "min_version" in vm
      and "installed_before" in vm and "starts_at" in vm
      and "KEY_ANNOUNCEMENT_IMPORTANT_LAST" in vm
      and "!ann.important" in app,
      "公告规格被改回（类型/重要级/强制更新/范围）")

# 17. 规则更新弹窗安装中/已安装禁用态配色（2026-12-27 用户报暗色反色异常：
# 安装中曾用 primary 高亮，深色反白像仍可点；已安装灰底 outline 却配
# onPrimary，深色黑字压 #404040 看不清。两态须灰底配 onSurface。）
manage = read("ManageScreen.kt")
check("update-dialog-installing-colors",
      "if (installed || applying) MiuixTheme.colorScheme.outline" in manage
      and "color = if (installed || applying)" in manage,
      "更新弹窗安装中/已安装配色被改回（禁用态须灰底配 onSurface）")

# 18. 商店批量安装与多选胶囊禁用态配色（2026-12-27 同类一并修：
# 灰底 outline 曾配 onPrimary，深色黑字压深灰看不清，须 onSurface；
# 多选胶囊横/竖两套都要带 enabled 门控。）
check("disabled-state-colors",
      "color = if (selected.isEmpty() || batchInstalling)" in store
      and app.count("action.enabled && (primary || danger)") == 2,
      "商店批量安装/多选胶囊禁用态配色被改回（灰底须配 onSurface）")

# 19. 主页历史搜索开关（2026-12-27 用户定：默认开、落盘，关时主页
# 三处布局都不显示历史；独立搜索页历史不受控制。）
home = read("screens/HomeScreen.kt")
search_page = read("screens/SearchPage.kt")
check("home-history-switch",
      "KEY_HOME_HISTORY_VISIBLE" in vm
      and "getBoolean(KEY_HOME_HISTORY_VISIBLE, true)" in vm
      and home.count("vm.homeHistoryVisible && vm.history.isNotEmpty()") == 3
      and mine.count("vm.updateHomeHistoryVisible") >= 4
      and "homeHistoryVisible" not in search_page,
      "主页历史开关口径被改回（默认开/主页三处门控/搜索页不受控）")

# 20. 收藏/浏览下拉切换（2026-12-27 用户定：标题旁下拉箭头、点任意
# 位置关菜单不切换、底栏图标文字同步、收藏用现有图标；浏览全部/热门/
# 最新胶囊，规则 browse_url 驱动。）
fav = read("FavoritesScreen.kt")
brand = read("Brand.kt")
check("favorites-browse-switch",
      "vm.updateBrowseMode(true)" in fav and "vm.updateBrowseMode(false)" in fav
      and "menuOpen = false" in fav
      and "BrowseContent" in fav
      and app.count("browseMode = vm.browseMode") >= 3
      and 'label = if (vm.browseMode && !vm.browseStandalone) "浏览" else "收藏"' in app
      and "browse_one" in vm and "it.browse && it.enabledInFile" in vm,
      "收藏/浏览切换口径被改回（下拉/点外关闭/底栏同步/browse_url）")

# 21. 经典浅色色块与背景区分（2026-12-27 用户报默认色块像缺色：
# cardGray 经典浅色曾与页面背景同为 #F2F3F5，须深一档。）
# 22. 浏览筛选（2026-12-27 用户定：语言全部/汉语/英语/日语默认全部，
# 类型磁力/网盘/全部，来源筛选，大小/时间排序；本地过滤不重新拉源。
# 语言默认汉语，类型全档文案「全部」。）
check("browse-filters",
      "enum class BrowseLanguage" in vm and 'ALL("全部")' in vm
      and "browseLanguageOf" in vm
      and "enum class BrowseKind" in vm and 'ALL("全部")' in vm
      and "mutableStateOf(BrowseLanguage.ZH)" in vm
      and "browseLanguage != BrowseLanguage.ZH" in vm
      and "browseVisibleResults" in vm and "browseSources" in vm
      and "clearBrowseFilters" in vm
      and "BrowseFilterSheet" in fav and "vm.browseVisibleResults" in fav
      and "没有符合筛选的内容" in fav,
      "浏览筛选口径被改回（语言/类型/来源/排序）")

check("classic-cardgray-contrast",
      "else -> Color(0xFFD8DDE6)" in brand
      and brand.count("Color(0xFFF2F3F5)") == 1
      and "Color(0xFF5B8DEF)" in mine,
      "经典浅色 cardGray 与页面背景同色/默认色点画浅灰被改回")

# 23. 浏览独立页与切换保持（2026-12-27 用户定：收藏/浏览切换落盘保持
# 直到再改；设置「浏览页独立显示」默认关，开则底栏四项独立页，
# 关则关闭独立恢复收藏页切换。）
check("browse-standalone",
      'KEY_BROWSE_MODE = "browse_mode"' in vm
      and "getBoolean(KEY_BROWSE_MODE, false)" in vm
      and "putBoolean(KEY_BROWSE_MODE, on)" in vm
      and 'KEY_BROWSE_STANDALONE = "browse_standalone"' in vm
      and "getBoolean(KEY_BROWSE_STANDALONE, false)" in vm
      and "fun updateBrowseStandalone" in vm
      and "fun ensureBrowseLoaded" in vm
      and "pageCount = { if (vm.browseStandalone) 4 else 3 }" in app
      and "browsePage = true" in app and "browsePage = if (vm.browseStandalone) false else null" in app
      and "browsePage == null" in fav
      and mine.count("浏览页独立显示") >= 2
      and "vm.updateBrowseStandalone(!vm.browseStandalone)" in mine,
      "浏览独立页/切换保持口径被改回")

# 24. 主页合并一级菜单入口放外观下方 + 二级页三开关（2026-12-27 用户定：
# 历史搜索/浏览页独立显示/预测性返回进主页二级页，外观页不再有预测性返回）
check("home-group-on-mine",
      'openPage("home")' in mine
      and mine.count('title = "主页"') >= 2
      and mine.index('title = "外观"') < mine.index('title = "主页"')
      and "HomeSettingsPage" in mine
      and mine.count('title = "历史搜索"') >= 2
      and mine.count('title = "浏览页独立显示"') >= 2
      and mine.count('title = "预测性返回"') == 2,
      "主页入口/二级页三开关口径被改回")
fav_text = read("FavoritesScreen.kt")
check("browse-predictive-back",
      "PredictiveBackPage(" in fav_text
      and "menuOpen = false" in fav_text
      and "showBrowseFilter = false" in fav_text,
      "浏览/菜单/筛选预测性返回被改回")

check("browse-switch-capsule-contrast",
      "fun switchCapsuleGray" in brand and "Color(0xFFE4E4EA)" in brand
      and "switchCapsuleGray()" in fav,
      "浅色收藏/浏览三角胶囊底与页面背景同色被改回")

check("browse-switch-animation",
      "animateFloatAsState" in fav and "browseSwitchTriangleRotation" in fav
      and "AnimatedVisibility" in fav and "scaleIn" in fav and "scaleOut" in fav
      and "triangleTarget += 180f" in fav and "menuSpinTarget += 360f" in fav
      and "看我给你整个活🌀" in fav and "你现在是不是很无聊" not in fav
      and "switchClickStreak >= 5" in fav and "lastSwitchClick < 2000L" in fav
      and 'Toast.makeText(\n                                        context, "看我给你整个活🌀"' in fav
      and "fun closeMenu()" in fav and fav.count("closeMenu()") >= 4,
      "收藏/浏览三角顺时针旋转/弹出/连点整活Toast/收回倒三角被改回")

check("browse-menu-close-on-tab-switch",
      "LaunchedEffect(pageActive, browsePage, menuOpen)" in fav
      and "if ((!pageActive || browsePage != null) && menuOpen)" in fav
      and "visible = menuOpen && browsePage == null && LocalPageActive.current" in fav,
      "收藏下拉切标签页自动收回被改回（三页保活切回菜单还开着）")

check("orchid-bubble",
      "送你的小花花🌸" in app and "Toast.makeText(" in app
      and "showOrchidBubble" not in app and "showTrickBubble" not in fav,
      "兰花/整活气泡应为应用内既有Toast而非玻璃卡")

manage = read("ManageScreen.kt")
runner = (ROOT / "engine/runner.py").read_text()
check("security-high-fixes",
      "apk_sha256" in vm and "更新包校验失败" in vm
      and 'startsWith("https://")' in vm and "RuleSearch-[A-Za-z0-9._-]+" in vm
      and "prefTypes" in vm and "备份设置数据损坏" in vm
      and "只恢复你信任来源的备份" in mine
      and "只导入你信任来源的规则包" in manage
      and "hook_sha256" in bridge and "hook_sha256" in vm
      and runner.index("def _call") < runner.index("import_module(mod_name)"),
      "高危修复口径被改回（更新哈希/文件名/https、备份白名单、hook提示/哈希/import时限）")



# 关于页与自动检查更新开关下不留细分割线（2026-12-28 用户定：与整体不搭）
_about_seg = mine[mine.index("private fun AboutPage"):mine.index("private fun AboutGradientHeader")]
_auto_idx = mine.index('text = "自动检查更新"')
_auto_seg = mine[_auto_idx:mine.index("WindowDropdownPreference", _auto_idx)]
check("no-thin-divider-about-autoupdate",
      ".height(0.5.dp)" not in _about_seg
      and ".height(0.5.dp)" not in _auto_seg,
      "关于页/自动检查更新下细线被加回")

# 恶意压缩包先查后解 + 链接探测内网拦截（2026-12-29）
check("zip-precheck-before-extract",
      "zipWithinLimits" in vm
      and vm.index("zipWithinLimits(\n                        bytes, 1000")
          < vm.index("ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->\n                    var e = zip.nextEntry")
      and "zip.readBytes()" not in vm
      and "备份文件过大" in mine,
      "压缩包限额预检被改回先解后查或备份读入无限额")
check("link-probe-intranet-block",
      "isPublicHttpTarget" in vm and "isNonPublicAddress" in vm
      and "instanceFollowRedirects = false" in vm
      and "手动跟重定向" in vm,
      "链接探测内网拦截/重定向逐跳校验被去掉")

print()
if failures:
    print(f"UI 审核未过：{len(failures)} 项 {failures}")
    sys.exit(1)
print("UI 审核全过")
