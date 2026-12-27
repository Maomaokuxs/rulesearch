"""从 rules/*.yaml 加载并校验规则。"""
from __future__ import annotations

import glob
import os
import re
import sys

import yaml

from .models import Rule

_REQUIRED_TOP = ("name", "request", "parse")


def _ensure_hooks_on_path() -> None:
    # hooks/ 目录允许规则用 "module:func" 挂 Python 解析钩子
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    hooks_dir = os.path.join(root, "hooks")
    if os.path.isdir(hooks_dir) and hooks_dir not in sys.path:
        sys.path.insert(0, hooks_dir)


def validate(data: dict, path: str) -> Rule:
    if not isinstance(data, dict):
        raise ValueError("规则必须是 YAML 映射")
    for key in _REQUIRED_TOP:
        if key not in data:
            raise ValueError(f"缺少必要字段: {key}")
    if not isinstance(data["name"], str) or not data["name"].strip():
        raise ValueError("name 必须是非空字符串")
    req = data["request"]
    if not isinstance(req, dict) or not isinstance(req.get("url"), str):
        raise ValueError("request.url 必填且必须是字符串")
    if "{keyword}" not in req["url"]:
        raise ValueError("request.url 必须包含 {keyword} 占位符")
    parse = data["parse"]
    if not isinstance(parse, dict) or "list" not in parse or "fields" not in parse:
        raise ValueError("parse.list / parse.fields 必填")
    fields = parse["fields"]
    if not isinstance(fields, dict) or "title" not in fields or "url" not in fields:
        raise ValueError("parse.fields 必须定义 title 和 url")
    hook = data.get("hook")
    if hook is not None and not (
        isinstance(hook, str)
        and re.fullmatch(r"[A-Za-z_][A-Za-z0-9_]*:[A-Za-z_][A-Za-z0-9_]*", hook)
    ):
        raise ValueError("hook 必须是 模块名:函数名 格式")
    browse_url = data.get("browse_url") or ""
    browse_hot_url = data.get("browse_hot_url") or ""
    for key, val in (("browse_url", browse_url), ("browse_hot_url", browse_hot_url)):
        if val and not (isinstance(val, str) and val.startswith(("http://", "https://"))):
            raise ValueError(f"{key} 必须是 http(s) 地址")
    enabled = data.get("enabled", True)
    if isinstance(enabled, str):
        enabled = enabled.strip().lower() not in ("false", "0", "no", "off", "")
    return Rule(
        name=data["name"].strip(),
        # type 只认 magnet，其余归网盘，避免结果进看不见的第三组
        type="magnet" if str(data.get("type", "pan")).lower() == "magnet" else "pan",
        enabled=bool(enabled),
        request=req,
        parse=parse,
        hook=hook,
        browse_url=browse_url if isinstance(browse_url, str) else "",
        browse_hot_url=browse_hot_url if isinstance(browse_hot_url, str) else "",
        path=path,
    )


def load_rules(rules_dir: str) -> tuple[list[Rule], list[str]]:
    """返回 (启用的规则, 加载错误列表)。"""
    _ensure_hooks_on_path()
    rules: list[Rule] = []
    errors: list[str] = []
    patterns = (
        glob.glob(os.path.join(rules_dir, "*.yaml"))
        + glob.glob(os.path.join(rules_dir, "*.yml"))
    )
    for path in sorted(patterns):
        try:
            with open(path, encoding="utf-8") as f:
                data = yaml.safe_load(f)
            rule = validate(data, path)
            # enabled:false 也加载展示（管理页可见），搜索时再排除，
            # 不再成看不见的孤儿规则
            rules.append(rule)
        except Exception as e:  # noqa: BLE001 —— 单条规则坏了不影响其他规则
            errors.append(f"{os.path.basename(path)}: {e}")
    return rules, errors
