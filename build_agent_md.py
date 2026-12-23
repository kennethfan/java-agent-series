#!/usr/bin/env python3
"""把 <篇目>.src.md 中的代码块替换为 code-N.png 引用，生成发布稿 <篇目>.md。

用法：python3 build_agent_md.py 01-Agent的本质
前提：先运行 build_agent_code.py <篇目> 生成同名代码截图（一个代码块一张图）。
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

BASE = Path(__file__).resolve().parent
stem = sys.argv[1] if len(sys.argv) > 1 else ""
if not stem:
    sys.exit("用法：python3 build_agent_md.py <篇目名>")

src = BASE / f"{stem}.src.md"
out = BASE / f"{stem}.md"
figs = BASE / f"{stem}-figs"
if not src.exists():
    sys.exit(f"找不到 {src.name}")

text = src.read_text(encoding="utf-8")
n = 0


def repl(m: re.Match) -> str:
    global n
    n += 1
    return f"![代码 {n}]({figs.name}/code-{n}.png)"


result = re.sub(r"```\w*\n.*?```", repl, text, flags=re.S)
missing = [i for i in range(1, n + 1) if not (figs / f"code-{i}.png").exists()]
if missing:
    sys.exit(f"缺少代码截图：{missing}，请先运行 build_agent_code.py {stem}")
out.write_text(result, encoding="utf-8")
print(f"源稿 {src.name} → 发布稿 {out.name}，代码块 {n} 个，图片 {n} 张")
