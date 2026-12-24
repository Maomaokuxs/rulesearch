<p align="center"><img src="docs/icon.png" width="128" alt="RuleSearch 图标"></p>

<h1 align="center">RuleSearch</h1>

<p align="center">让搜索更简单</p>

<p align="center"><a href="https://maomaokuxs.github.io/rulesearch/">官网</a></p>

RuleSearch 是一款规则引擎式聚合搜索 Android 应用。它把「去哪里搜、
怎么解析结果」从应用本体里拆出来，做成一条条可安装、可启停、
可更新的规则：应用只负责并发执行规则、聚合整理结果，
具体覆盖哪些来源由你自己挑。刚安装时没有任何规则，
进规则商店按需装，用哪个装哪个，不用的随时停用或删除。

手机端独立运行，不依赖电脑，不需要注册账号。搜索结果逐条流式
呈现，不用等全部来源返回；筛选、排序、链接有效性标记和内容过滤
帮你在大量结果里快速定位。收藏、足迹、历史与设置都保存在本地，
支持一键备份导出，换机或重装后导入即可恢复。

外观上提供 Miuix 与经典双样式、深浅色、莫奈动态取色、全局背景图
和玻璃效果，低端设备也能流畅运行。应用与规则的更新都在应用内完成，
网络不通时自动切换备用源。

## 界面一览

| 搜索首页 | 我的 | 外观与玻璃 |
| --- | --- | --- |
| ![搜索首页](docs/screenshots/01-home.png) | ![我的](docs/screenshots/02-mine.png) | ![外观](docs/screenshots/03-appearance.png) |

| 关于 | 深色外观 | 经典样式 |
| --- | --- | --- |
| ![关于](docs/screenshots/04-about.png) | ![深色外观](docs/screenshots/05-appearance-dark.png) | ![经典样式](docs/screenshots/06-classic-home.png) |

## 功能

### 搜索

- **聚合搜索**：多条规则并发检索，网盘 / 磁力分标签，结果逐条流式出现，
  不用等全部搜完；「没有结果」只在全部检索结束后才提示。
- **筛选与排序**：网盘品牌、文件大小、更新时间、仅看有效链接；
  网盘链接查分享页失效标记，失效结果变灰；磁力做格式校验。
- **内容过滤**：内置限制词加用户自定义词拦截，强 / 弱分级，
  歧义词须与引流特征同现才拦，给文艺影视留宽容；
  累计计数只统计自己添加的词。添加支持多行粘贴（一行一词、自动去重），
  词表可 txt 导入导出。
- **收藏与足迹**：收藏支持多选（全选 / 复制 / 分享 / 删除），
  足迹记录打开过的结果。

### 规则

- **规则商店**：刚安装没有任何内置规则，进商店自己挑着装；
  商店清单与规则下载自动切源（GitHub → jsdelivr → Gitee），
  哪个通走哪个，国内网络也能装。
- **规则管理**：启用 / 停用、版本号常驻、健康检测
  （含已关掉与已失效的规则，结果落盘）；已失效规则整行置灰但不自动关，
  搜索时自动跳过。长按多选删除，只有自己导入的规则可删。
- **规则导入导出**：规则包 zip 导入 / 导出，方便分享与迁移。

### 外观

- **双样式**：Miuix（默认）与经典（简约）可切换；
  低端设备首次启动默认经典，保证流畅。深浅色（跟随系统 / 浅色 / 深色）、
  高亮色（莫奈动态取色 + 固定色）可调。
- **玻璃效果**（仅 Miuix）：关闭 / 高斯模糊 / 液态玻璃三档，
  底栏为悬浮胶囊；「全局适配」开关控制搜索框、分段控件、卡片、弹窗等
  是否跟随玻璃，关掉则只有底栏 / 多选胶囊保持玻璃。
  液态玻璃带边缘折射，需 Android 13+，低版本自动回退毛玻璃。
- **全局背景图**：从相册选图做背景，遮罩强度可调保证文字可读；
  莫奈取色有背景图时取背景图色，否则取系统桌面壁纸色。
- **应用图标**：浅蓝 R 主图标，另有 8 款替代图标可在外观里更换。
- **字体**：内置 MiSans（默认）与系统字体可切换。本应用使用了 MiSans 字体。
- **预测性返回**：二级页返回手势带缩放预览，可开关；关闭时直接横移退出。

### 数据与更新

- **备份与恢复**：「我的 → 备份」一键导出 / 导入用户数据
  （已装规则及启用状态、收藏、历史、足迹、用户过滤词、设置、背景图），
  换机、重装先导出再导入即可。
- **应用内更新**：自动 / 手动检查更新，底部弹窗提示，应用内下载 APK 安装；
  GitHub 拉不到时自动切 Gitee 源。更新日志按版本折叠查看，
  同一版本提醒有节制，可跳过某个版本。
- **多选**：结果、收藏、规则管理、规则商店、足迹、内容过滤均可长按多选；
  悬浮模式下底栏胶囊直接切换为多选功能栏，返回键先退出多选。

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

- 规则是 YAML 描述（搜索 URL 模板 + CSS 选择器 + 字段映射），
  复杂站点可挂 Python 钩子。
- Android 端：Chaquopy 把 `engine/` 打进 APK，Kotlin 薄 UI 壳经
  `engine_bridge` 调用。Python 引擎源码只改 `android/app/src/python-src/`，
  `src/main/python/` 是构建生成物。
- 桌面端：同一套 `engine/`，可直接跑 CLI 验证规则。

## 编写规则

一条规则就是一个 YAML 文件，放在 `rules/` 目录下
（`*.yaml` / `*.yml`），文件名建议按类型加前缀，
如 `pan-xxx.yaml`、`magnet-xxx.yaml`。规则描述三件事：
去哪搜（`request`）、结果在哪（`parse.list`）、
每条结果的字段怎么取（`parse.fields`）。
完整字段说明见 [rules/README.md](rules/README.md)。

### 最小示例

下面是虚构站点的示例，照着改选择器即可：

```yaml
name: "示例盘搜"          # 规则名，显示在结果来源里
type: pan                # pan（网盘）| magnet（磁力）
version: "1"             # 规则版本，改规则后必须升，见下
enabled: true            # false 则跳过这条规则

request:
  url: "https://example.com/s?q={keyword}"  # {keyword} 会被编码后替换
  method: GET            # GET | POST，默认 GET
  timeout: 15            # 秒
  # encoding: utf-8      # 不写则自动检测
  # headers:             # 需要时覆盖默认请求头
  #   Cookie: "..."

parse:
  list: "div.result"     # CSS 选择器：每条结果的容器
  url_base: "https://example.com"  # 相对链接补全用，可省略
  fields:
    title: {select: "a.t", attr: text}    # attr: text 取文本
    url:   {select: "a.t", attr: href}    # 其他值取该属性
    size:  {select: "span.s", attr: text} # 可选
    time:  {select: "span.t", attr: text} # 可选
```

### 字段要点

- 必填：`name`、`request.url`、`parse.list`、`parse.fields`，
  且 `fields` 里必须定义 `title` 和 `url`；缺了加载时会报错，
  错误记入 `errors`，不影响其他规则。
- `request.url` 必须包含 `{keyword}` 占位符，
  引擎会做 URL 编码后替换。
- `fields` 每个字段的 `select` 是相对 `list` 容器的 CSS 选择器
  （省略则用容器本身）；`attr: text` 取文本，
  `href` / `src` 等取对应属性。找不到的字段返回空字符串，不报错。
- `size`、`time` 为可选字段，站点没有就不写。
- 单条结果解析失败会被跳过；整条规则请求失败记入 `errors`，
  不影响其他规则的聚合。
- 复杂站点（需要多步请求、特殊解析）可挂 Python 钩子：
  在 `hooks/` 下写模块，规则里加
  `hook: "mymodule:parse_func"`，函数签名
  `parse_func(html, keyword, rule)`，返回结果列表。

### 调试与维护流程

```bash
# 桌面验证：输出 JSON，results 是聚合结果，errors 列失败原因
python -m engine search "测试词" --rules rules/
```

1. 改完规则先在桌面跑上面的命令，确认能出结果、`errors` 无报错。
2. 升规则的 `version`（如 `"1"` → `"2"`）——不升的话，
   应用会认为没有更新，商店里拉不到新版。
3. 在仓库根目录跑 `python3 gen_manifest.py` 重新生成
   `rules/manifest.json` 商店清单
   （可用 `python3 gen_manifest.py --check` 校验清单是否最新）。
4. 提交并推送；应用检查更新时先拉清单，
   只下载新增或 `version` 变了的规则。

## 维护指南

1. **站点挂了 / 结构变了**：先 `curl -A "Mozilla/5.0 ..." "搜索URL"` 看返回，
   确认是反爬、改版还是站点死了，再改选择器或换 hook。
2. **新增站点**：在 `rules/` 加一个 yaml，桌面 `python -m engine search`
   验证出结果，升规则 version 后跑 `gen_manifest.py` 更新商店清单。
3. **被限流**：规则是并发请求的，给单站加 `timeout`、或在 `runner.py` 里加节流。
4. **Miuix**：用 git submodule 锁在 `v0.9.4`（它不在 Maven Central 上，
   不要尝试从 Central 拉）。

## 许可

GPL-3.0，见 [LICENSE](LICENSE)。应用内「我的 → 关于 → 开源许可」
列有全部第三方组件许可。