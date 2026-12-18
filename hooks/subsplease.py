"""SubsPlease JSON API 解析：{标题: {downloads: [{res, magnet}]}}。"""
import json


def parse(html, keyword, rule):
    try:
        data = json.loads(html)
    except Exception:
        return []
    out = []
    for title, item in (data or {}).items():
        for d in item.get("downloads") or []:
            magnet = d.get("magnet") or ""
            if not magnet:
                continue
            res = d.get("res") or ""
            out.append({
                "title": f"{title} [{res}p]" if res else title,
                "url": magnet,
                "time": item.get("release_date") or "",
            })
    return out
