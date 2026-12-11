"""YTS (yts.pw)：电影磁力站 JSON API，torrents 数组带 hash，拼成 magnet 链接。"""
import json


def parse(html: str, keyword: str, rule) -> list[dict]:
    try:
        data = json.loads(html)
    except Exception:  # noqa: BLE001
        return []
    if data.get("status") != "ok":
        return []
    movies = (data.get("data") or {}).get("movies") or []
    out = []
    for m in movies[:10]:
        title = (m.get("title_long") or m.get("title") or "").strip()
        if not title:
            continue
        for t in m.get("torrents") or []:
            h = (t.get("hash") or "").strip()
            if not h:
                continue
            quality = (t.get("quality") or "").strip()
            size = (t.get("size") or "").strip()
            seeds = t.get("seeds")
            label = title
            if quality:
                label += f" [{quality}]"
            if seeds is not None:
                label += f"（做种 {seeds}）"
            out.append(
                {
                    "title": label,
                    "url": f"magnet:?xt=urn:btih:{h}",
                    "size": size,
                    "time": str(m.get("year") or ""),
                }
            )
    return out
