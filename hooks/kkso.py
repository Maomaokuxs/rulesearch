"""夸克搜解析：页面内嵌 var list = [{title,url,times,...}]。"""
import json
import re


def parse(html, keyword, rule):
    m = re.search(r"var list\s*=\s*(\[)", html)
    if not m:
        return []
    try:
        # raw_decode 按 JSON 结构取数组，标题里含 "];" 也不会提前截断
        items, _ = json.JSONDecoder().raw_decode(html[m.start(1):])
    except Exception:
        return []
    out = []
    for it in items if isinstance(items, list) else []:
        if not isinstance(it, dict):
            continue
        title = str(it.get("title") or it.get("name") or "").strip()
        url = str(it.get("url") or "").strip()
        if title and url:
            out.append({"title": title, "url": url, "time": str(it.get("times") or "")})
    return out
