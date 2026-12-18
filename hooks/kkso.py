"""夸克搜解析：页面内嵌 var list = [{title,url,times,...}]。"""
import json
import re


def parse(html, keyword, rule):
    m = re.search(r"var list = (\[.*?\]);", html, re.S)
    if not m:
        return []
    try:
        items = json.loads(m.group(1))
    except Exception:
        return []
    out = []
    for it in items:
        title = (it.get("title") or it.get("name") or "").strip()
        url = (it.get("url") or "").strip()
        if title and url:
            out.append({"title": title, "url": url, "time": it.get("times") or ""})
    return out
