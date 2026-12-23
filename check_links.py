#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""检查 Java Agent 系列文章链接（离线本地校验，不访问网络）。

覆盖：
1. Markdown（README、总纲、全部 .md/.src.md）：去掉代码块与行内代码后，
   检查 [text](local)、图片与引用式链接的本地目标（文件或目录）存在；
2. HTML（含 index.html）：检查无 NUL 占位符；所有 <a> 锚文本非空；
   本地 <a href> 与 <img src> 文件存在；打印明细与统计。
外链的在线状态由人工/网络检查（GitHub、规范文档等）；本脚本不发起网络请求。
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

BASE = Path(__file__).resolve().parent

MD_LINK = re.compile(r'!?\[([^\]]*)\]\(([^)\s]+)(?:\s+"[^"]*")?\)')
MD_REF = re.compile(r'^\[([^\]]+)\]:\s*(\S+)', re.M)
# 仅检查真正的 HTML 标签，避免正文中的示例尖括号
HTML_A = re.compile(r'<a\b[^>]*href="([^"]+)"[^>]*>(.*?)</a>', re.S | re.I)
HTML_IMG = re.compile(r'<img\b[^>]*src="([^"]+)"', re.I)


def strip_md_code(text: str) -> str:
    text = re.sub(r"```.*?```", "", text, flags=re.S)
    text = re.sub(r"`[^`\n]+`", "", text)
    return text


def is_external(url: str) -> bool:
    return url.startswith(("http://", "https://", "mailto:", "javascript:", "data:"))


def resolve_local(source: Path, url: str) -> tuple[Path, bool]:
    path = url.split("#", 1)[0].split("?", 1)[0].strip("<>")
    target = (source.parent / path).resolve()
    root = BASE.resolve()
    inside = target == root or root in target.parents
    return target, inside and target.exists()


def check_markdown() -> tuple[int, list[str]]:
    files = [BASE / "README.md", BASE / "00-系列总纲.md"] + sorted(BASE.glob("*.md"))
    errors: list[str] = []
    total = 0
    for f in files:
        text = strip_md_code(f.read_text(encoding="utf-8"))
        urls = [m.group(2) for m in MD_LINK.finditer(text)]
        urls += [m.group(2) for m in MD_REF.finditer(text)]
        for url in urls:
            if is_external(url) or url.startswith("#"):
                continue
            total += 1
            target, ok = resolve_local(f, url)
            if not ok:
                errors.append(f"{f.name}: 本地链接不存在或越界: {url} -> {target}")
    return total, errors


def check_html() -> tuple[int, list[str]]:
    files = sorted(BASE.glob("*.html"))
    errors: list[str] = []
    total_img = 0
    total_a = 0
    for f in files:
        html = f.read_text(encoding="utf-8")
        if "\x00" in html:
            errors.append(f"{f.name}: HTML 含 NUL 占位符（构建脚本行内代码/链接替换异常）")
        for m in HTML_A.finditer(html):
            url, inner = m.group(1), m.group(2)
            text = re.sub(r"<[^>]+>", "", inner).strip()
            if not text:
                errors.append(f"{f.name}: <a> 锚文本为空: href={url}")
            if is_external(url) or url.startswith(("#", "mailto:", "javascript:")):
                continue
            total_a += 1
            target, ok = resolve_local(f, url)
            if not ok:
                errors.append(f"{f.name}: HTML 本地链接不存在: {url} -> {target}")
        for m in HTML_IMG.finditer(html):
            url = m.group(1)
            if is_external(url):
                continue
            total_img += 1
            target, ok = resolve_local(f, url)
            if not ok:
                errors.append(f"{f.name}: HTML 图片不存在: {url} -> {target}")
    return total_a + total_img, errors


def main() -> int:
    md_total, md_errors = check_markdown()
    html_total, html_errors = check_html()
    errors = md_errors + html_errors
    print(f"Markdown 本地链接: {md_total}；HTML 本地链接/图片: {html_total}；错误: {len(errors)}")
    for e in errors:
        print("  ERROR:", e)
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
