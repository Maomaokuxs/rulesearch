"""搜盘鸭 (sopanya.com)：夸克/百度/阿里等网盘聚合搜索。

流程：列表页 /s/{kw}.html -> 每条进详情页 /d/{id}.html ->
详情页内嵌真实网盘分享链接。详情页并发抓取（默认取前 15 条）。
"""
import re
from concurrent.futures import ThreadPoolExecutor
from urllib.parse import urljoin

import requests
from bs4 import BeautifulSoup

BASE = "https://sopanya.com"
UA = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
    "AppleWebKit/537.36 (KHTML, like Gecko) "
    "Chrome/120.0.0.0 Safari/537.36"
)
DETAIL_LIMIT = 15
PAN_RE = re.compile(
    r"https?://(?:pan\.baidu\.com|pan\.quark\.cn|www\.alipan\.com|"
    r"www\.aliyundrive\.com|drive\.uc\.cn|pan\.xunlei\.com|"
    r"www\.123pan\.com|www\.123pan\.cn|cloud\.189\.cn|"
    r"www\.lanzou[a-z]*\.com|yun\.139\.com)/[^\s\"'<>\\]+"
)


def _fetch_detail(href: str) -> str | None:
    """抓详情页，返回第一个网盘分享链接，失败返回 None。"""
    try:
        r = requests.get(href, headers={"User-Agent": UA}, timeout=10)
        m = PAN_RE.search(r.text)
        if m:
            return m.group(0).rstrip(").,;")
    except Exception:  # noqa: BLE001
        return None
    return None


def parse(html: str, keyword: str, rule) -> list[dict]:
    soup = BeautifulSoup(html, "html.parser")
    items: list[tuple[str, str, str]] = []
    seen = set()
    for card in soup.select("article.networkResultCard"):
        a = card.select_one("a.networkResultTitle[href]")
        if not a:
            continue
        href = (a.get("href") or "").strip()
        title = a.get_text(strip=True)
        if not href or not title or "{{" in title or href in seen:
            continue
        seen.add(href)
        meta = card.select_one(".networkResultMeta")
        date = ""
        if meta:
            m = re.search(r"\d{4}-\d{2}-\d{2}", meta.get_text(" ", strip=True))
            date = m.group(0) if m else ""
        items.append((title, urljoin(BASE, href), date))
        if len(items) >= DETAIL_LIMIT:
            break
    if not items:
        return []
    with ThreadPoolExecutor(max_workers=6) as ex:
        urls = list(ex.map(_fetch_detail, [h for _, h, _ in items]))
    out = []
    for (title, _, date), url in zip(items, urls):
        if url:
            out.append({"title": title, "url": url, "time": date})
    return out
