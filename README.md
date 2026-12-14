# RuleSearch

规则引擎式网盘 / 磁力聚合搜索 Android 应用。手机端独立运行，不依赖电脑。
现行发布版 0.2.0（GitHub Releases）。

## 功能

- **聚合搜索**：多条规则并发检索，网盘 / 磁力分标签，结果逐条流式出现；
  支持筛选（网盘品牌、大小、时间、仅看有效链接）、排序与链接有效性检测。
- **规则商店**：刚安装没有任何内置规则，进商店自己挑着装；
  规则可启用 / 停用、检测健康状态、多选删除。
- **收藏与足迹**：收藏支持多选（全选 / 复制 / 分享 / 删除），足迹记录打开过的结果。
- **多选**：结果、收藏、规则管理、规则商店、足迹、内容过滤均可多选；
  悬浮模式下底栏胶囊直接切换为多选功能栏，返回键先退出多选。
- **内容过滤**：内置限制词加用户自定义词拦截；累计计数只统计用户词命中。
- **双样式**：Miuix（默认）与经典（简约）可切换，深浅色与高亮色可调。
- **玻璃效果**（仅 Miuix）：关闭 / 高斯模糊 / 液态玻璃三档，底栏为悬浮胶囊；
  「全局适配」开关控制搜索框、分段控件、弹窗、弹层等其他组件是否跟随玻璃，
  关掉则只有底栏 / 多选胶囊保持玻璃。液态折射需 Android 13+，低版本自动回退毛玻璃。
- **字体**：内置 MiSans（默认）与系统字体可切换。本应用使用了 MiSans 字体。
- **应用内更新**：自动 / 手动检查 GitHub Release，底部弹窗提示，
  应用内下载 APK 并安装，更新日志按版本折叠查看。

## 架构

```
┌─ android/                 Android 壳（Kotlin + Compose + Miuix）
│   └─ Chaquopy 内嵌 Python → 直接调用 engine/
├─ engine/                  规则引擎核心（Python，手机/桌面共用）
│   ├─ models.py            SearchResult / Rule 数据模型
│   ├─ loader.py            从 rules/*.yaml 加载并校验规则
│   ├─ runner.py            并发执行规则、聚合去重
│   ├─ http.py              请求会话（UA/超时/编码）
│   └─ __main__.py          CLI：python -m engine search "关键词"
├─ rules/                   规则文件（YAML），自维护
│   └─ README.md            规则格式说明
└─ hooks/                   可选：复杂站点的 Python 解析钩子
```

- 规则是 YAML 描述（搜索 URL 模板 + CSS 选择器 + 字段映射），复杂站点可挂 Python 钩子。
- Android 端：Chaquopy 把 `engine/` 打进 APK，Kotlin 薄 UI 壳经 `engine_bridge` 调用。
  Python 引擎源码只改 `android/app/src/python-src/`，`src/main/python/` 是构建生成物。
- 桌面端：同一套 `engine/`，可直接跑 CLI 验证规则。

## 快速开始（桌面验证引擎）

```bash
python3 -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
python -m engine search "关键词"
```

## 维护指南

1. **站点挂了 / 结构变了**：先 `curl -A "Mozilla/5.0 ..." "搜索URL"` 看返回，
   确认是反爬、改版还是站点死了，再改选择器或换 hook。
2. **新增站点**：在 `rules/` 加一个 yaml，桌面 `python -m engine search` 验证出结果，
   升规则 version 后跑 `gen_manifest.py` 更新商店清单。
3. **被限流**：规则是并发请求的，给单站加 `timeout`、或在 `runner.py` 里加节流。
4. **Miuix**：用 git submodule 锁在 `v0.9.4`（它不在 Maven Central 上，
   不要尝试从 Central 拉）。
