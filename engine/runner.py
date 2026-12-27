"""并发执行规则并聚合结果。"""
from __future__ import annotations

import importlib
import importlib.util
import os
import threading
import time
from concurrent.futures import ThreadPoolExecutor
from urllib.parse import quote, quote_plus, urljoin, urlparse

from bs4 import BeautifulSoup

from .http import new_session
from .models import Rule, SearchResult


def build_url(rule: Rule, keyword: str) -> str:
    # 路径段里空格必须 %20（quote_plus 的 + 在路径里是字面加号），
    # 查询串里才用 + 表示空格
    url = rule.request["url"]
    path, sep, query = url.partition("?")
    path = path.replace("{keyword}", quote(keyword, safe=""))
    if sep:
        query = query.replace("{keyword}", quote_plus(keyword))
        return path + "?" + query
    return path


def _subst_keyword(value, keyword: str):
    """params/data 里的 {keyword} 占位符替换（requests 会再编码，给原文）。"""
    if isinstance(value, str):
        return value.replace("{keyword}", keyword)
    if isinstance(value, dict):
        return {k: _subst_keyword(v, keyword) for k, v in value.items()}
    if isinstance(value, list):
        return [_subst_keyword(v, keyword) for v in value]
    return value


def _url_ok(url: str) -> bool:
    return urlparse(url).scheme.lower() in ("http", "https", "magnet")


def _extract_field(item, spec: dict) -> str:
    sel = spec.get("select")
    attr = spec.get("attr", "text")
    target = item.select_one(sel) if sel else item
    if target is None:
        return ""
    if attr == "text":
        return target.get_text(strip=True)
    return (target.get(attr) or "").strip()


def _parse_html(rule: Rule, html: str) -> list[SearchResult]:
    soup = BeautifulSoup(html, "html.parser")
    base = rule.parse.get("url_base", "")
    fields = rule.parse["fields"]
    results: list[SearchResult] = []
    for el in soup.select(rule.parse["list"]):
        try:
            title = _extract_field(el, fields["title"])
            url = _extract_field(el, fields["url"])
            if not title or not url:
                continue
            url = urljoin(base or rule.request["url"], url)
            if not _url_ok(url):
                continue
            results.append(
                SearchResult(
                    title=title,
                    url=url,
                    size=_extract_field(el, fields["size"]) if "size" in fields else "",
                    time=_extract_field(el, fields["time"]) if "time" in fields else "",
                    source=rule.name,
                    kind=rule.type,
                )
            )
        except Exception:
            continue  # 单条解析失败跳过，不中断整页
    return results


def _run_hook(rule: Rule, html: str, keyword: str, deadline=None) -> list[SearchResult]:
    mod_name, func_name = rule.hook.split(":")
    # 只允许 hooks 目录里的模块：yaml-only 规则不能借 hook 调任意模块
    spec = importlib.util.find_spec(mod_name)
    origin = os.path.abspath(spec.origin) if spec and spec.origin else ""
    if os.path.basename(os.path.dirname(origin)) != "hooks":
        raise ValueError(f"hook 模块不在 hooks 目录: {mod_name}")
    fn = getattr(importlib.import_module(mod_name), func_name)
    # hook 可能逐条跟详情页串行请求：放守护线程跑，总时限到了就放弃等待，
    # 不让一条慢规则无限拖住整搜（线程本身无法强杀，但不再阻塞聚合）
    box = {}

    def _call():
        try:
            box["rows"] = fn(html, keyword, rule) or []
        except Exception as e:  # noqa: BLE001
            box["error"] = e

    t = threading.Thread(target=_call, daemon=True)
    t.start()
    wait = None
    if deadline is not None:
        wait = max(0.1, deadline - time.monotonic())
    t.join(wait)
    if t.is_alive():
        raise TimeoutError("hook total_timeout exceeded")
    if "error" in box:
        raise box["error"]
    out: list[SearchResult] = []
    rows = box.get("rows", [])
    if not isinstance(rows, list):
        return out
    for d in rows:
        if not isinstance(d, dict):
            continue
        r = SearchResult(
            title=str(d.get("title") or "").strip(),
            url=str(d.get("url") or "").strip(),
            size=str(d.get("size") or "").strip(),
            time=str(d.get("time") or "").strip(),
            source=rule.name,
            kind=rule.type,
        )
        if r.title and r.url and _url_ok(r.url):
            out.append(r)
    return out


def run_rule(rule: Rule, keyword: str, url_override: str = "") -> tuple[list[SearchResult], str | None]:
    """执行单条规则，返回 (结果, 错误信息)。永不抛异常。

    url_override 非空时用它代替 request.url（浏览页无关键词列表）。
    """
    try:
        req = rule.request
        # 每条规则都有总时限（默认 35 秒，规则可调 total_timeout）：
        # 读不活动超时兜不住慢滴流，流式读取并按总时长截断
        total_timeout = min(120.0, max(1.0, float(req.get("total_timeout") or 35)))
        deadline = time.monotonic() + total_timeout
        # 规则里写的 timeout 是读超时（此前写死 5 秒、字段形同虚设）
        read_timeout = min(60.0, max(1.0, float(req.get("timeout") or 20)))
        resp = new_session(req.get("headers")).request(
            str(req.get("method", "GET")).upper(),
            url_override or build_url(rule, keyword),
            timeout=(5, read_timeout),
            params=_subst_keyword(req.get("params"), keyword),
            data=_subst_keyword(req.get("data"), keyword),
            stream=True,
        )
        resp.raise_for_status()
        chunks = []
        size = 0
        for chunk in resp.iter_content(chunk_size=8192):
            if time.monotonic() > deadline:
                resp.close()
                raise TimeoutError(f"total_timeout {total_timeout}s exceeded")
            size += len(chunk)
            if size > 8 * 1024 * 1024:
                resp.close()
                raise ValueError("响应体超过 8MB 上限")
            chunks.append(chunk)
        content = b"".join(chunks)
        declared = req.get("encoding") or (
            resp.encoding if resp.encoding and resp.encoding.lower() != "iso-8859-1" else None
        )
        html = content.decode(declared or "utf-8", errors="replace")
        if html.count("\ufffd") > 2:
            # 中文站常是 GBK：乱码时在 utf-8/gb18030 里挑乱码少的
            for enc in ("utf-8", "gb18030"):
                alt = content.decode(enc, errors="replace")
                if alt.count("\ufffd") < html.count("\ufffd"):
                    html = alt
        if rule.hook:
            return _run_hook(rule, html, keyword, deadline), None
        return _parse_html(rule, html), None
    except Exception as e:  # noqa: BLE001
        return [], f"{rule.name}: {type(e).__name__}: {e}"


def search_all(
    keyword: str,
    rules: list[Rule],
    max_workers: int = 8,
    blocked_words: list[str] | None = None,
    count_blocked_words: list[str] | None = None,
) -> tuple[list[dict], list[str], int]:
    """并发跑所有规则，返回 (去重后的结果 dict 列表, 错误列表, 被过滤条数)。

    blocked_words：标题含其中任意词（不区分大小写）即过滤，用于去广告/色情。
    count_blocked_words：被过滤条数只统计命中这份词表的；
    None 表示全部拦截都计数（旧口径）。
    """
    blocked = [w.strip().lower() for w in (blocked_words or []) if w.strip()]
    count_words = (
        None
        if count_blocked_words is None
        else [w.strip().lower() for w in count_blocked_words if w.strip()]
    )

    def is_blocked(title: str) -> bool:
        t = title.lower()
        return any(w in t for w in blocked)

    results: list[SearchResult] = []
    errors: list[str] = []
    with ThreadPoolExecutor(max_workers=max_workers) as pool:
        for res, err in pool.map(lambda r: run_rule(r, keyword), rules):
            results.extend(res)
            if err:
                errors.append(err)
    seen: set[str] = set()
    uniq: list[dict] = []
    filtered = 0
    for r in results:
        key = _dedup_key(r.url)
        if key in seen:
            continue
        seen.add(key)
        if blocked and is_blocked(r.title):
            if count_words is None or any(
                w in r.title.lower() for w in count_words
            ):
                filtered += 1
            continue
        uniq.append(r.to_dict())
    return uniq, errors, filtered


def _dedup_key(url: str) -> str:
    """磁力按 xt 归一（dn/tr 参数不同算同一条），其余按原文。"""
    if url.lower().startswith("magnet:"):
        for part in url.split("?", 1)[-1].split("&"):
            if part.lower().startswith("xt="):
                return "magnet:" + part[3:].lower()
    return url
