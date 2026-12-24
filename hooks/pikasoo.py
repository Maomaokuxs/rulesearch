"""皮卡搜索 (pikasoo.top)：新版站点 JSON API 解析。

旧搜索页 /search/?q= 已下线（404），现走 /api/search?q={kw}&provider=
返回 {"items": [{title, url, pwd, size, shared, ...}]}。
"""
import json


def _human_size(n) -> str:
    try:
        v = float(n)
    except (TypeError, ValueError):
        return ""
    if v <= 0:
        return ""
    for unit in ("B", "KB", "MB", "GB", "TB"):
        if v < 1024 or unit == "TB":
            return f"{v:.1f}{unit}" if unit != "B" else f"{int(v)}B"
        v /= 1024
    return ""


def parse(html: str, keyword: str, rule) -> list[dict]:
    try:
        data = json.loads(html)
    except Exception:  # noqa: BLE001
        return []
    out = []
    for it in data.get("items") or []:
        title = (it.get("title") or "").strip()
        url = (it.get("url") or "").strip()
        if not title or not url.startswith("http"):
            continue
        pwd = (it.get("pwd") or "").strip()
        if pwd and "pwd=" not in url:
            url += ("&" if "?" in url else "?") + f"pwd={pwd}"
        out.append(
            {
                "title": title,
                "url": url,
                "size": _human_size(it.get("size")),
                "time": str(it.get("shared") or "")[:10],
            }
        )
    return out
