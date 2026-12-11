"""皮卡搜索 (pikasoo.top)：结果项里混有站内推广（非网盘链接），只保留网盘域名。"""
from bs4 import BeautifulSoup

PAN_HOSTS = (
    "pan.quark.cn",
    "pan.baidu.com",
    "pan.xunlei.com",
    "aliyundrive.com",
    "cloud.189.cn",
    "pan.wo.cn",
    "drive.uc.cn",
    "pan.qq.com",
    "caiyun.139.com",
    "123pan.com",
    "115.com",
    "yun.360.cn",
)


def _is_pan(url: str) -> bool:
    return any(h in url for h in PAN_HOSTS)


def parse(html: str, keyword: str, rule) -> list[dict]:
    soup = BeautifulSoup(html, "html.parser")
    out = []
    for item in soup.select("div.search-item"):
        a = item.select_one("a")
        title_el = item.select_one("h2.search-title")
        if not a or not title_el:
            continue
        url = (a.get("href") or "").strip()
        title = title_el.get_text(strip=True)
        if not url or not title or not _is_pan(url):
            continue
        size_el = item.select_one("div.search-file-size")
        size = size_el.get_text(strip=True) if size_el else ""
        out.append({"title": title, "url": url, "size": size})
    return out
