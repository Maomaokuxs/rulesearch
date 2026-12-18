# hooks/

复杂站点的 Python 解析钩子。规则 YAML 里写 `hook: "模块名:函数名"`，例如：

```yaml
hook: "mysite:parse"
```

对应 `hooks/mysite.py`：

```python
def parse(html, keyword, rule):
    # 返回 [{"title":..., "url":..., "size":..., "time":...}, ...]
    ...
```

`hooks/` 会被自动加入 `sys.path`（见 `engine/loader.py`）。Android 端不打包 hooks：商店安装/更新规则时按模块名从仓库 `hooks/` 下载到用户目录，zip 导入也可带 .py。hook 模块只能放在 hooks 目录里，规则不能借 hook 调用任意 Python 模块。
