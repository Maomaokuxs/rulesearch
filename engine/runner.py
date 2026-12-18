"""并发执行规则并聚合结果。"""
from __future__ import annotations

import importlib
import threading
import time
from concurrent.futures import ThreadPoolExecutor
from urllib.parse import quote_plus, urljoin

from bs4 import BeautifulSoup

from .http import new_session
from .models import Rule, SearchResult


def build_url(rule: Rule, keyword: str) -> str:
    return rule.request["url"].replace("{keyword}", quote_plus(keyword))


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
            if base:
                url = urljoin(base, url)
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
    for d in box.get("rows", []):
        r = SearchResult(
            title=d.get("title", ""),
            url=d.get("url", ""),
            size=d.get("size", ""),
            time=d.get("time", ""),
            source=rule.name,
            kind=rule.type,
        )
        if r.title and r.url:
            out.append(r)
    return out


def run_rule(rule: Rule, keyword: str) -> tuple[list[SearchResult], str | None]:
    """执行单条规则，返回 (结果, 错误信息)。永不抛异常。"""
    try:
        req = rule.request
        # 每条规则都有总时限（默认 35 秒，规则可调 total_timeout）：
        # 读不活动超时兜不住慢滴流，流式读取并按总时长截断
        total_timeout = float(req.get("total_timeout") or 35)
        deadline = time.monotonic() + total_timeout
        resp = new_session(req.get("headers")).request(
            req.get("method", "GET").upper(),
            build_url(rule, keyword),
            timeout=(5, 5),
            params=req.get("params"),
            data=req.get("data"),
            stream=True,
        )
        resp.raise_for_status()
        encoding = req.get("encoding") or "utf-8"
        chunks = []
        for chunk in resp.iter_content(chunk_size=8192):
            if time.monotonic() > deadline:
                resp.close()
                raise TimeoutError(f"total_timeout {total_timeout}s exceeded")
            chunks.append(chunk)
        content = b"".join(chunks)
        html = content.decode(encoding, errors="replace")
        if not req.get("encoding") and html.count("\ufffd") > 20:
            # 无声明编码的中文站常是 GBK：乱码多时回退 gb18030
            alt = content.decode("gb18030", errors="replace")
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
        if blocked and is_blocked(r.title):
            if count_words is None or any(
                w in r.title.lower() for w in count_words
            ):
                filtered += 1
            continue
        if r.url not in seen:
            seen.add(r.url)
            uniq.append(r.to_dict())
    return uniq, errors, filtered
