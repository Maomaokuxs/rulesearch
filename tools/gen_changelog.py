#!/usr/bin/env python3
"""生成 changelog.json：各版本更新日志，供 Gitee 镜像路读取。

发版同步时运行：GitHub Release 发布后跑本脚本，把生成的
changelog.json 与 update.json 一起同步到 Gitee 镜像仓库。
数据来自 GitHub releases 列表（跳过草稿），新版在前。
"""
import json
import subprocess
import sys
from pathlib import Path

REPO = "Maomaokuxs/rulesearch"


def main() -> int:
    out = subprocess.run(
        ["gh", "api", f"repos/{REPO}/releases?per_page=20"],
        capture_output=True, text=True, check=True,
    ).stdout
    releases = json.loads(out)
    entries = []
    for rel in releases:
        if rel.get("draft"):
            continue
        tag = rel.get("tag_name", "")
        if not tag:
            continue
        published = rel.get("published_at") or ""
        date = ""
        if len(published) >= 10:
            date = f"{int(published[5:7])}月{int(published[8:10])}日"
        entries.append({
            "tag_name": tag,
            "date": date,
            "body": rel.get("body") or "",
        })
    if not entries:
        print("没有取到任何 Release，不写文件", file=sys.stderr)
        return 1
    target = Path(__file__).resolve().parent.parent / "changelog.json"
    target.write_text(
        json.dumps(entries, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(f"已写 {target}，共 {len(entries)} 个版本")
    return 0


if __name__ == "__main__":
    sys.exit(main())
