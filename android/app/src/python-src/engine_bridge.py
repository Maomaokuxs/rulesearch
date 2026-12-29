"""Chaquopy 入口：给 Kotlin 层暴露搜索 / 规则列表 / 规则管理 / 单规则测试。

rules/ 目录与本文件同级（构建时由 gradle syncPython 任务从仓库根目录同步）。
用户自建规则放在 Kotlin 层传入的 user_rules_dir，同名时覆盖内置规则。
"""
import hashlib
import json
import os
import re
import requests
import sys
import time

_HERE = os.path.dirname(os.path.abspath(__file__))
if _HERE not in sys.path:
    sys.path.insert(0, _HERE)

import yaml

from engine.http import new_session
from engine.loader import load_rules, validate
from engine.runner import run_rule, search_all

_RULES_DIR = os.path.join(_HERE, "rules")
# 规则清单：App 检查更新先拉这一个文件，再按需下载变了的条目。
# 由仓库根的 gen_manifest.py 从 rules/*.yaml 生成。
_MANIFEST_URL = (
    "https://raw.githubusercontent.com/Maomaokuxs/rulesearch"
    "/main/rules/manifest.json"
)
_user_rules_dir = None
_rules_cache = None


def _user_hooks_dir():
    """用户规则配套的 hook 目录：filesDir/hooks，与 filesDir/rules 并列。"""
    if _user_rules_dir:
        return os.path.join(os.path.dirname(_user_rules_dir), "hooks")
    return None


def init(user_rules_dir):
    """Kotlin 层启动时调用一次，传入 app filesDir 下的 rules 目录。"""
    global _user_rules_dir
    _user_rules_dir = user_rules_dir
    # 用户 hook 目录也加进 sys.path：商店装下来的带 hook 规则才能找到自己的 hook
    hooks_dir = _user_hooks_dir()
    if hooks_dir:
        os.makedirs(hooks_dir, exist_ok=True)
        if hooks_dir not in sys.path:
            sys.path.insert(0, hooks_dir)
    reload_rules()


def _builtin_blocklist_path():
    """内置过滤词表（打包在 APK 内，用户不可见、不可改）。"""
    return os.path.join(_HERE, "blocked_words.txt")


def _user_blocklist_path():
    """用户自建过滤词表（内容过滤页增删）。"""
    if not _user_rules_dir:
        return None
    state_path = os.path.join(
        os.path.dirname(_user_rules_dir), "state", "blocked_words.txt"
    )
    if os.path.exists(state_path):
        return state_path
    # 兼容旧路径：filesDir 根目录散放的同名文件（Kotlin 层会迁移）
    return os.path.join(os.path.dirname(_user_rules_dir), "blocked_words.txt")


def _read_blocklist(path):
    """读一份过滤词表，去重保序。"""
    words = []
    seen = set()
    if not path:
        return words
    try:
        with open(path, encoding="utf-8") as f:
            for ln in f:
                w = ln.strip()
                if w and not w.startswith("#") and w not in seen:
                    seen.add(w)
                    words.append(w)
    except OSError:
        pass
    return words


# 弱拦截引流特征：歧义词与这些同现才拦，单独出现不拦（防误伤影视文艺作品）
_TRAP_WORDS = [
    "加微信", "加qq", "加vx", "微信号", "qq号", "私聊", "免费看", "免费下载",
    "下载地址", "点击下载", "扫码", "网址", "http", "www.", ".com", "注册送",
    "领取", "红包", "兼职", "日赚", "赚钱",
]


def _read_builtin_tiers():
    """内置词表分级：# strong 段强拦截，# weak 段弱拦截，其余默认强拦截。"""
    strong, weak = [], []
    section = "strong"
    try:
        with open(_builtin_blocklist_path(), encoding="utf-8") as f:
            for ln in f:
                w = ln.strip()
                if not w:
                    continue
                if w.startswith("#"):
                    tag = w.lstrip("#").strip().lower()
                    if tag in ("strong", "weak"):
                        section = tag
                    continue
                (strong if section == "strong" else weak).append(w)
    except OSError:
        pass
    return strong, weak


def _load_blocklists():
    """返回 (内置强拦截词, 用户词, 内置弱拦截词)。

    计数口径只认用户词——内置命中照常拦截、不计入累计过滤数。
    用户词表里历史残留的内置词也剔除，免得内置词借用户文件被计数。
    """
    strong, weak = _read_builtin_tiers()
    # 内置过滤始终强制生效，无开关
    builtin_lower = {w.lower() for w in strong + weak}
    user = [
        w
        for w in _read_blocklist(_user_blocklist_path())
        if w.lower() not in builtin_lower
    ]
    return strong, user, weak


def _is_blocked(title_lower, strong_words, weak_words):
    """强拦截命中直接拦；弱拦截须与引流特征同现才拦。"""
    if any(w in title_lower for w in strong_words):
        return True
    if weak_words and any(w in title_lower for w in weak_words):
        return any(t in title_lower for t in _TRAP_WORDS)
    return False


def get_builtin_blocklist():
    """返回内置过滤词表 JSON（供 Kotlin 界面过滤显示用，用户不可见）。"""
    words = []
    try:
        with open(_builtin_blocklist_path(), encoding="utf-8") as f:
            for ln in f:
                w = ln.strip()
                if w and not w.startswith("#"):
                    words.append(w)
    except OSError:
        pass
    return json.dumps(words, ensure_ascii=False)


def reload_rules():
    """导入/删除/更新规则后调用，清空缓存并失效已加载的用户 hook。"""
    global _rules_cache
    _rules_cache = None
    hooks_dir = _user_hooks_dir()
    if hooks_dir:
        prefix = os.path.abspath(hooks_dir) + os.sep
        for mod_name, mod in list(sys.modules.items()):
            origin = getattr(mod, "__file__", "") or ""
            if os.path.abspath(origin).startswith(prefix):
                sys.modules.pop(mod_name, None)
    return list_rules()


def _rules():
    global _rules_cache
    if _rules_cache is None:
        rules, _ = load_rules(_RULES_DIR)
        if _user_rules_dir and os.path.isdir(_user_rules_dir):
            user_rules, _ = load_rules(_user_rules_dir)
            names = {r.name for r in user_rules}
            # 同名用户规则覆盖内置规则
            rules = user_rules + [r for r in rules if r.name not in names]
        # 同名只留一条（用户规则在前优先），防管理/搜索双条不一致
        seen = set()
        deduped = []
        for r in rules:
            if r.name not in seen:
                seen.add(r.name)
                deduped.append(r)
        _rules_cache = deduped
    return _rules_cache


def _is_user_rule(rule):
    return bool(
        _user_rules_dir
        and os.path.abspath(rule.path).startswith(os.path.abspath(_user_rules_dir))
    )


def _rule_meta(rule):
    """读规则文件的 version / update_url（可选字段）。"""
    try:
        with open(rule.path, encoding="utf-8") as f:
            data = yaml.safe_load(f) or {}
        return {
            "version": str(data.get("version") or ""),
            "update_url": data.get("update_url") or "",
        }
    except Exception:  # noqa: BLE001
        return {"version": "", "update_url": ""}


def list_rules():
    """返回所有规则的 name/type/source/version，供 Kotlin 层做搜索源管理。"""
    items = []
    for r in _rules():
        meta = _rule_meta(r)
        items.append(
            {
                "name": r.name,
                "type": r.type,
                "source": "user" if _is_user_rule(r) else "builtin",
                "version": meta["version"],
                "has_update_url": bool(meta["update_url"]),
                "enabled": bool(getattr(r, "enabled", True)),
                "browse": bool(getattr(r, "browse_url", "")),
                "browse_hot": bool(getattr(r, "browse_hot_url", "")),
            }
        )
    return json.dumps(items, ensure_ascii=False)


def search(keyword, only_names_json=None):
    """only_names_json：只跑这些规则（JSON 数组字符串；None 或空表示全部）。

    注：不用直接传 list——Chaquopy 的 callAttr 不会自动把 Java List
    转成 Python list（'ArrayList' object is not iterable），走 JSON 最稳。
    """
    rules = _rules()
    if only_names_json:
        names = set(json.loads(only_names_json))
        rules = [r for r in rules if r.name in names]
    builtin, user, weak = _load_blocklists()
    results, errors, filtered = search_all(
        keyword,
        rules,
        blocked_words=builtin + user,
        count_blocked_words=user,
    )
    # 弱拦截须与引流特征同现才拦，与 search_one 口径一致
    weak_words = [w.strip().lower() for w in weak if w.strip()]
    if weak_words:
        results = [
            r for r in results
            if not _is_blocked(str(r.get("title", "")).lower(), [], weak_words)
        ]
    return json.dumps(
        {"results": results, "errors": errors, "filtered": filtered},
        ensure_ascii=False,
    )


def search_one(name, keyword):
    """单条规则流式搜索：只跑一条，Kotlin 层并发调用、哪条先回来先展示。

    过滤口径与 search 相同（内置 + 用户词标题命中即过滤）；
    filtered 只计用户词命中的条数，内置词命中不计数。
    本条内按 url 去重，跨规则去重由 Kotlin 层做。永不抛异常。
    返回 {results, error, filtered}。
    """
    rule = next((r for r in _rules() if r.name == name), None)
    if rule is None:
        return json.dumps(
            {"results": [], "error": "找不到规则", "filtered": 0},
            ensure_ascii=False,
        )
    return _run_filtered(rule, keyword)


def _run_filtered(rule, keyword, url_override=""):
    """跑一条规则并按搜索同口径过滤/去重，search_one 与 browse_one 共用。"""
    builtin, user, weak = _load_blocklists()
    strong = [w.strip().lower() for w in builtin + user if w.strip()]
    weak_words = [w.strip().lower() for w in weak if w.strip()]
    count_words = [w.strip().lower() for w in user if w.strip()]
    results, error = run_rule(rule, keyword, url_override=url_override)
    seen = set()
    uniq = []
    filtered = 0
    filtered_total = 0
    for r in results:
        title = r.title.lower()
        if _is_blocked(title, strong, weak_words):
            filtered_total += 1
            # 同时命中两类只按用户词计一次；纯内置词命中不计数
            if any(w in title for w in count_words):
                filtered += 1
            continue
        if r.url not in seen:
            seen.add(r.url)
            uniq.append(r.to_dict())
    return json.dumps(
        {
            "results": uniq,
            "error": error,
            "filtered": filtered,
            "filtered_total": filtered_total,
        },
        ensure_ascii=False,
    )


def browse_one(name, mode="latest"):
    """浏览页单条：无关键词拉最新/热门列表，过滤口径与 search_one 相同。

    mode: latest 用 browse_url，hot 用 browse_hot_url（无热门地址返回空）。
    返回 {results, error, filtered, filtered_total}，永不抛异常。
    """
    rule = next((r for r in _rules() if r.name == name), None)
    if rule is None:
        return json.dumps(
            {"results": [], "error": "找不到规则", "filtered": 0, "filtered_total": 0},
            ensure_ascii=False,
        )
    url = rule.browse_hot_url if mode == "hot" else rule.browse_url
    if not url:
        return json.dumps(
            {"results": [], "error": None, "filtered": 0, "filtered_total": 0},
            ensure_ascii=False,
        )
    return _run_filtered(rule, "", url_override=url)


def test_rule(name, keyword):
    """单条规则试跑：返回 {results, error, elapsed_ms}，永不抛异常。

    失败会自动重试一次：网站偶发的超时/503/连接重置很常见，
    避免"搜得到但检测显示异常"的误报。
    """
    rule = next((r for r in _rules() if r.name == name), None)
    if rule is None:
        return json.dumps(
            {"results": [], "error": "找不到规则", "elapsed_ms": 0},
            ensure_ascii=False,
        )
    t0 = time.time()
    results, error = run_rule(rule, keyword)
    retried = False
    transient = ("Timeout", "Connection", "502", "503", "504", "429", "reset")
    if error and any(t in error for t in transient):
        time.sleep(2)
        results, error = run_rule(rule, keyword)
        retried = True
    elapsed_ms = int((time.time() - t0) * 1000)
    return json.dumps(
        {
            "results": [r.to_dict() for r in results],
            "error": error,
            "elapsed_ms": elapsed_ms,
            "retried": retried and error is None,
        },
        ensure_ascii=False,
    )


def validate_rule(yaml_text):
    """导入前校验 YAML，返回 {ok, name, type} 或 {ok:false, error}。"""
    try:
        if len(yaml_text or "") > 512 * 1024:
            raise ValueError("规则文件过大")
        data = yaml.safe_load(yaml_text)
        rule = validate(data, "<import>")
        return json.dumps(
            {"ok": True, "name": rule.name, "type": rule.type},
            ensure_ascii=False,
        )
    except Exception as e:  # noqa: BLE001
        return json.dumps(
            {"ok": False, "error": f"{type(e).__name__}: {e}"},
            ensure_ascii=False,
        )


def get_rule_yaml(name):
    """取规则原文（导出用），找不到返回空串。"""
    rule = next((r for r in _rules() if r.name == name), None)
    if rule is None:
        return ""
    try:
        with open(rule.path, encoding="utf-8") as f:
            return f.read()
    except OSError:
        return ""


def _ver_key(v):
    parts = []
    for x in str(v or "").strip().lstrip("v").split("."):
        try:
            parts.append(int(x))
        except ValueError:
            parts.append(0)
    return parts


def _is_newer(new_ver, cur_ver):
    """只认严格更新的版本，防清单回退导致降级覆盖。"""
    if not new_ver:
        return False
    if not cur_ver:
        return True
    a, b = _ver_key(new_ver), _ver_key(cur_ver)
    n = max(len(a), len(b))
    return a + [0] * (n - len(a)) > b + [0] * (n - len(b))


def _file_sha256(path):
    try:
        with open(path, "rb") as f:
            return hashlib.sha256(f.read()).hexdigest()
    except OSError:
        return ""


def _fetch_rule_yaml(url, expected_sha=""):
    """下载并校验一条规则，返回 (name, version, yaml_text)。

    清单给了 sha256 就验下载内容本身，防镜像陈旧/串话/篡改。
    """
    raw = _http_get_bytes(url)
    if expected_sha and hashlib.sha256(raw).hexdigest() != expected_sha:
        raise ValueError("下载内容与清单 sha256 不一致")
    text = raw.decode("utf-8")
    data = yaml.safe_load(text)
    rule = validate(data, "<update>")
    return rule.name, str(data.get("version") or ""), text


def check_updates(mirror_enabled=True):
    """先拉 rules/manifest.json 再按需下载，返回 [{name, current_version,
    new_version, new_yaml, file, is_new} | {name, error}]。

    清单里有、本地没有的是新规则；清单里 version 比本地新的是更新；
    清单里没有、本地有的不动。清单拉不到时回落到旧的逐条 update_url 检查。
    """
    _set_mirror_enabled(mirror_enabled)
    try:
        entries = _fetch_manifest()
    except Exception:  # noqa: BLE001 —— 清单拉不到时回落旧逻辑
        return _check_updates_legacy()
    out = []
    failed = 0
    local = {r.name: r for r in _rules()}
    for entry in entries:
        if not isinstance(entry, dict):
            continue
        name = entry.get("name") or ""
        url = entry.get("update_url") or ""
        filename = entry.get("file") or os.path.basename(url)
        if not name or not url:
            continue
        # 先拿清单里的 version+hash 比对：同版同内容不下载；
        # 同版内容变了（清单修内容/本地改过）也提示，可重装覆盖
        manifest_ver = str(entry.get("version") or "")
        manifest_sha = str(entry.get("sha256") or "")
        local_modified = False
        if name in local:
            current_ver = _rule_meta(local[name])["version"]
            if manifest_ver and not _is_newer(manifest_ver, current_ver):
                if manifest_ver != current_ver:
                    continue  # 清单版本更旧，不降级
                if not manifest_sha or manifest_sha == _file_sha256(local[name].path):
                    continue
                local_modified = True
        try:
            remote_name, new_ver, new_yaml = _fetch_rule_yaml(url, manifest_sha)
            if remote_name != name:
                failed += 1
                continue
            if name not in local:
                out.append(
                    {
                        "name": name,
                        "current_version": "",
                        "new_version": new_ver,
                        "new_yaml": new_yaml,
                        "file": filename,
                        "is_new": True,
                        "hook_sha256": str(entry.get("hook_sha256") or ""),
                    }
                )
            else:
                current_ver = _rule_meta(local[name])["version"]
                if _is_newer(new_ver, current_ver) or local_modified:
                    out.append(
                        {
                            "name": name,
                            "current_version": current_ver,
                            "new_version": new_ver,
                            "new_yaml": new_yaml,
                            "file": filename,
                            "is_new": False,
                            "local_modified": local_modified,
                            "hook_sha256": str(entry.get("hook_sha256") or ""),
                        }
                    )
        except Exception:  # noqa: BLE001 —— 单条查不到就跳过
            failed += 1
    if failed:
        out.append(
            {"name": "部分规则", "error": f"{failed} 条暂时查不到更新，可稍后再试"}
        )
    return json.dumps(out, ensure_ascii=False)


def _check_updates_legacy():
    """旧逻辑：逐条按本地规则的 update_url 检查（清单拉不到时回落）。"""
    out = []
    failed = 0
    for r in _rules():
        meta = _rule_meta(r)
        url = meta["update_url"]
        if not url:
            continue
        try:
            remote_name, new_ver, new_yaml = _fetch_rule_yaml(url)
            if remote_name != r.name:
                failed += 1
            elif _is_newer(new_ver, meta["version"]):
                out.append(
                    {
                        "name": r.name,
                        "current_version": meta["version"],
                        "new_version": new_ver,
                        "new_yaml": new_yaml,
                        "file": os.path.basename(r.path),
                        "is_new": False,
                    }
                )
        except Exception:  # noqa: BLE001 —— 单条查不到就跳过
            failed += 1
    if failed:
        out.append(
            {"name": "部分规则", "error": f"{failed} 条暂时查不到更新，可稍后再试"}
        )
    return json.dumps(out, ensure_ascii=False)


# 规则源多源顺序尝试：GitHub 主源 -> jsdelivr 镜像 -> 国内镜像。
# 国内镜像（Gitee/GitCode）仓库建好后把 raw 基础地址填进 _DOMESTIC_BASE
# 即可启用，留空表示未配置、跳过。地址一律英文路径。
_RAW_BASE = "https://raw.githubusercontent.com/Maomaokuxs/rulesearch/main/"
_JSDELIVR_BASE = "https://cdn.jsdelivr.net/gh/Maomaokuxs/rulesearch@main/"
_DOMESTIC_BASE = "https://gitee.com/Maomaokuxs/rulesearch/raw/main/"
_SOURCES = [
    ("GitHub", _RAW_BASE),
    ("jsdelivr 镜像", _JSDELIVR_BASE),
    ("国内镜像", _DOMESTIC_BASE),
]
_last_source = ""
# 镜像源开关（默认启用）：关时只走 GitHub 主源，不试 jsdelivr/国内镜像。
_mirror_enabled = True


def _set_mirror_enabled(enabled):
    global _mirror_enabled
    _mirror_enabled = bool(enabled)


def _read_capped(resp, cap=2 * 1024 * 1024):
    chunks, size = [], 0
    for chunk in resp.iter_content(chunk_size=8192):
        size += len(chunk)
        if size > cap:
            resp.close()
            raise ValueError("下载内容超过大小上限")
        chunks.append(chunk)
    return b"".join(chunks)


def _http_get_bytes(url, timeout=15):
    """GET bytes（2MB 上限）；raw.githubusercontent 地址按源顺序尝试。"""
    global _last_source
    if not url.startswith(_RAW_BASE):
        resp = new_session().get(url, timeout=(5, timeout), stream=True)
        resp.raise_for_status()
        return _read_capped(resp)
    rel = url[len(_RAW_BASE):]
    last_err = None
    for name, base_url in (_SOURCES if _mirror_enabled else _SOURCES[:1]):
        if not base_url:
            continue
        try:
            resp = new_session().get(base_url + rel, timeout=(5, timeout), stream=True)
            resp.raise_for_status()
            raw = _read_capped(resp)
            _last_source = name
            return raw
        except Exception as e:  # noqa: BLE001
            last_err = e
    raise last_err


def _http_get_text(url, timeout=15):
    return _http_get_bytes(url, timeout).decode("utf-8", errors="replace")


def _fetch_manifest():
    """拉规则清单，返回 entries 列表；拉不到抛异常。"""
    manifest = json.loads(_http_get_text(_MANIFEST_URL))
    entries = manifest.get("rules") or []
    if not isinstance(entries, list):
        raise ValueError("manifest 格式不对：rules 不是列表")
    return entries


def delisted_rules(mirror_enabled=True):
    """本地已装、商店清单已无的官方规则（已下线）。

    只认 update_url 指向官方仓库 rules/ 的用户规则：自建/导入的
    第三方规则不在商店清单里是正常的，不能误报下线。清单拉不到
    或为空时返回 error，Kotlin 层保留旧标记、不做任何删除提示。
    """
    _set_mirror_enabled(mirror_enabled)
    try:
        entries = _fetch_manifest()
    except Exception:  # noqa: BLE001
        return json.dumps(
            [{"error": "清单拉取失败"}], ensure_ascii=False
        )
    names = {
        e.get("name")
        for e in entries
        if isinstance(e, dict) and e.get("name")
    }
    if not names:
        return json.dumps(
            [{"error": "清单为空"}], ensure_ascii=False
        )
    official_prefix = _RAW_BASE + "rules/"
    out = []
    for rule in _rules():
        if not _is_user_rule(rule) or rule.name in names:
            continue
        meta = _rule_meta(rule)
        if meta["update_url"].startswith(official_prefix):
            out.append(
                {
                    "name": rule.name,
                    "type": rule.type,
                    "version": meta["version"],
                    "file": os.path.basename(rule.path),
                }
            )
    return json.dumps(out, ensure_ascii=False)


def fetch_store(mirror_enabled=True):
    """规则商店：拉清单并与本地比 version，返回每条的安装状态。

    status: installed=已装且最新 / update=有新版 / new=清单有、本地没有。
    清单拉不到时返回 [{"error": ...}]，Kotlin 层只在页面内显示、不弹气泡。
    """
    _set_mirror_enabled(mirror_enabled)
    try:
        entries = _fetch_manifest()
    except requests.exceptions.RequestException:
        return json.dumps(
            [{"error": "网络连接失败，请检查网络后重试"}],
            ensure_ascii=False,
        )
    except Exception:  # noqa: BLE001
        return json.dumps([{"error": "清单拉取失败，请稍后再试"}], ensure_ascii=False)
    local = {r.name: r for r in _rules()}
    out = []
    for entry in entries:
        if not isinstance(entry, dict):
            continue
        name = entry.get("name") or ""
        url = entry.get("update_url") or ""
        if not name or not url:
            continue
        ver = str(entry.get("version") or "")
        item = {
            "name": name,
            "type": entry.get("type") or "pan",
            "version": ver,
            "file": entry.get("file") or os.path.basename(url),
            "update_url": url,
            "source": _last_source,
        }
        if name in local:
            local_ver = _rule_meta(local[name])["version"]
            item["local_version"] = local_ver
            sha = str(entry.get("sha256") or "")
            same_content = not sha or sha == _file_sha256(local[name].path)
            item["status"] = (
                "update"
                if _is_newer(ver, local_ver) or (ver == local_ver and not same_content)
                else "installed"
            )
        else:
            item["local_version"] = ""
            item["status"] = "new"
        out.append(item)
    return json.dumps(out, ensure_ascii=False)


_HOOKS_URL_BASE = (
    "https://raw.githubusercontent.com/Maomaokuxs/rulesearch/main/hooks/"
)
_MODULE_RE = re.compile(r"^[A-Za-z_][A-Za-z0-9_]*$")


def _download_hook_if_missing(yaml_text, expected_sha=""):
    """yaml 声明了 hook 时同步最新 hook（不只缺失时）。

    下载的 py 先编译校验再写入用户目录；下载失败保留旧 hook 不报错，
    规则本体更新不被 hook 网络问题拖死。
    """
    try:
        data = yaml.safe_load(yaml_text) or {}
    except Exception:  # noqa: BLE001
        return
    hook = data.get("hook") or ""
    if ":" not in hook:
        return
    module = hook.split(":", 1)[0].strip()
    if not _MODULE_RE.match(module):
        return
    hooks_dir = _user_hooks_dir() or os.path.join(_HERE, "hooks")
    os.makedirs(hooks_dir, exist_ok=True)
    target = os.path.join(hooks_dir, module + ".py")
    # 无清单哈希时不覆盖已有 hook（防旧清单/回落路径静默换代码），缺失才补
    if not expected_sha and os.path.exists(target):
        return
    try:
        raw = _http_get_bytes(_HOOKS_URL_BASE + module + ".py")
        if expected_sha and hashlib.sha256(raw).hexdigest() != expected_sha:
            return
        text = raw.decode("utf-8")
        compile(text, module + ".py", "exec")
    except Exception:  # noqa: BLE001 —— 拉不到/校验不过就用现有 hook
        return
    try:
        with open(target, encoding="utf-8") as f:
            if f.read() == text:
                return
    except OSError:
        pass
    with open(target, "w", encoding="utf-8") as f:
        f.write(text)
    # 已加载的旧模块失效，下次搜索用新 hook
    sys.modules.pop(module, None)


def _install_one(entry):
    """按清单条目下载并安装一条规则，返回 (ok, error)。"""
    name = entry.get("name") or ""
    url = entry.get("update_url") or ""
    filename = entry.get("file") or os.path.basename(url)
    if not name or not url:
        return False, "没有下载地址"
    try:
        remote_name, _new_ver, new_yaml = _fetch_rule_yaml(
            url, str(entry.get("sha256") or "")
        )
        if remote_name != name:
            return False, "规则名不匹配"
        _download_hook_if_missing(new_yaml, str(entry.get("hook_sha256") or ""))
        if not apply_rule_update(name, new_yaml, filename):
            return False, "写入失败"
        return True, ""
    except Exception as e:  # noqa: BLE001
        return False, str(e)


def install_store_rules(names_json, mirror_enabled=True):
    """规则商店批量安装：清单只拉一次，返回 {"installed": [...], "failed": {name: error}}。"""
    _set_mirror_enabled(mirror_enabled)
    try:
        names = json.loads(names_json)
    except Exception:  # noqa: BLE001
        names = []
    if not isinstance(names, list):
        names = []
    try:
        entries = _fetch_manifest()
    except Exception:  # noqa: BLE001
        return json.dumps(
            {"installed": [], "failed": {n: "清单拉取失败" for n in names}},
            ensure_ascii=False,
        )
    by_name = {
        e.get("name"): e
        for e in entries
        if isinstance(e, dict) and e.get("name")
    }
    installed = []
    failed = {}
    for name in names:
        entry = by_name.get(name)
        if entry is None:
            failed[name] = "清单里没有这条规则"
            continue
        ok, err = _install_one(entry)
        if ok:
            installed.append(name)
        else:
            failed[name] = err
    return json.dumps(
        {"installed": installed, "failed": failed}, ensure_ascii=False
    )


def delete_user_rule(name):
    """删除用户自建规则（仅 user 来源），返回是否成功。"""
    rule = next((r for r in _rules() if r.name == name), None)
    if rule is None or not _is_user_rule(rule):
        return False
    hook = getattr(rule, "hook", None)
    try:
        os.remove(rule.path)
    except OSError:
        return False
    # 没有其他规则再用这个 hook 就一并删，免得残留被日后同名规则复用
    if hook and ":" in hook:
        module = hook.split(":", 1)[0]
        still_used = any(
            (getattr(r, "hook", "") or "").split(":", 1)[0] == module
            for r in _rules() if r.name != name
        )
        hooks_dir = _user_hooks_dir()
        if not still_used and hooks_dir and _MODULE_RE.match(module):
            try:
                os.remove(os.path.join(hooks_dir, module + ".py"))
            except OSError:
                pass
    reload_rules()
    return True


def apply_rule_update(name, new_yaml, filename="", hook_sha256=""):
    """写入新版规则 YAML 并重载，返回是否成功。

    一律写用户规则目录（_user_rules_dir）：新规则、或覆盖内置规则时
    都落到这里，source 变 user、才可删；文件名只取 basename 且限 .yaml/.yml。
    用户规则原地覆盖自己的文件。
    """
    rule = next((r for r in _rules() if r.name == name), None)
    try:
        validated = validate(yaml.safe_load(new_yaml), "<update>")
        if validated.name != name:
            return False
        if rule is not None and _is_user_rule(rule):
            path = rule.path
        else:
            safe = os.path.basename(filename or "")
            if not safe.endswith((".yaml", ".yml")) or safe.startswith("."):
                # 没给可用文件名时，沿用本地同名规则的文件名
                safe = os.path.basename(rule.path) if rule is not None else ""
            if not safe.endswith((".yaml", ".yml")) or safe.startswith(".") or not _user_rules_dir:
                return False
            os.makedirs(_user_rules_dir, exist_ok=True)
            path = os.path.join(_user_rules_dir, safe)
            # 文件名与另一条已有规则撞了：换名落盘，不静默覆盖对方
            owner = next(
                (r for r in _rules()
                 if os.path.abspath(r.path) == os.path.abspath(path) and r.name != name),
                None,
            )
            if owner is not None:
                stem, ext = os.path.splitext(safe)
                path = os.path.join(_user_rules_dir, f"{stem}-2{ext}")
        tmp = path + ".tmp"
        with open(tmp, "w", encoding="utf-8") as f:
            f.write(new_yaml)
        os.replace(tmp, path)
    except Exception:  # noqa: BLE001
        return False
    _download_hook_if_missing(new_yaml, hook_sha256 or "")
    reload_rules()
    return True
