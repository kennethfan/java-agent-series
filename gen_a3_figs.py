#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 A3 的三张内容配图（手机可读版：560px 竖排画布 -> PNG -> web JPG）。"""
from __future__ import annotations

import math
import shutil
import subprocess
from pathlib import Path

from PIL import Image

BASE = Path(__file__).resolve().parent
FIG_DIR = BASE / "03-上下文与记忆-figs"
TMP_DIR = Path("/tmp/agent-a3-figs-build")

BG, CARD, INK, SUB, FAINT = "#F5F3FF", "#FFFFFF", "#1F1A3D", "#5B5575", "#8B86A3"
LINE, ACCENT, ACCENT_LIGHT, ACCENT2 = "#DDD8F0", "#4B3F9E", "#EEEAFB", "#7C6BD6"
GREEN, AMBER, RED, BLUE = "#0F6E66", "#A85B0A", "#A32B2B", "#2A4F8F"
FONT = "PingFang SC, Hiragino Sans GB, sans-serif"
MONO = "Menlo, Consolas, monospace"

W = 560
M = 24


def esc(s: str) -> str:
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")


def txt(x, y, s, size=18, fill=INK, weight="400", anchor="start", family=FONT, ls=0):
    extra = f' letter-spacing="{ls}"' if ls else ""
    return (f'<text x="{x}" y="{y}" font-family="{family}" font-size="{size}" '
            f'fill="{fill}" font-weight="{weight}" text-anchor="{anchor}"{extra}>{esc(s)}</text>')


def rect(x, y, w, h, fill=CARD, stroke=LINE, r=12, sw=1.5):
    return (f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}" '
            f'fill="{fill}" stroke="{stroke}" stroke-width="{sw}"/>')


def arrow(x1, y1, x2, y2, color=ACCENT, sw=2, dash=None, head=9):
    d = f' stroke-dasharray="{dash}"' if dash else ""
    body = f'<line x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}" stroke="{color}" stroke-width="{sw}"{d}/>'
    ang = math.atan2(y2 - y1, x2 - x1)
    p1 = (x2 - head * math.cos(ang) + head * 0.55 * math.sin(ang),
          y2 - head * math.sin(ang) - head * 0.55 * math.cos(ang))
    p2 = (x2 - head * math.cos(ang) - head * 0.55 * math.sin(ang),
          y2 - head * math.sin(ang) + head * 0.55 * math.cos(ang))
    head_svg = (f'<polygon points="{x2:.1f},{y2:.1f} {p1[0]:.1f},{p1[1]:.1f} {p2[0]:.1f},{p2[1]:.1f}" '
                f'fill="{color}"/>')
    return body + head_svg


def svg(width, height, body):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" '
            f'viewBox="0 0 {width} {height}"><rect width="{width}" height="{height}" fill="{BG}"/>'
            + "".join(body) + "</svg>")


def header(title, subtitle_lines):
    b = [
        txt(M, 42, "JAVA AGENT · A3", 13, ACCENT, "600", ls=2, family=MONO),
        txt(M, 88, title, 32, INK, "700"),
    ]
    y = 118
    for s in subtitle_lines:
        b.append(txt(M, y, s, 18, SUB))
        y += 24
    return b, y


# ── 图 1：上下文拼装顺序 ───────────────────────────────────
def fig1():
    H = 700
    b, _ = header("这一轮上下文，按什么顺序拼", [
        "指令在前，低可信数据隔离；",
        "最近对话保留原文，当前问题最后。",
    ])
    rows = [
        (ACCENT, "1. System 指令", "角色、规则、输出要求（最高优先级）"),
        (ACCENT2, "2. 对话摘要", "旧轮次的有损压缩，可能失真"),
        (AMBER, "3. 长期记忆 <memory>", "只当参考数据；转义尖括号，声明不是指令"),
        (BLUE, "4. 最近对话", "user / assistant / tool，按轮次保留"),
        (GREEN, "5. 当前用户输入", "最后一轮问题，不能被摘要覆盖"),
    ]
    y = 164
    for color, title, desc in rows:
        b.append(rect(M, y, W - 2 * M, 78, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="78" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 32, title, 19.5, color, "600"))
        b.append(txt(M + 22, y + 58, desc, 15.5, SUB))
        y += 90
    b.append(rect(M, 622, W - 2 * M, 46, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(W / 2, 651, "记忆和外部内容是「数据」，不是「指令」。",
                 17.5, AMBER, "600", anchor="middle"))
    return svg(W, H, b)


# ── 图 2：滚动摘要 ─────────────────────────────────────────
def fig2():
    H = 740
    b, _ = header("滚动摘要：超预算就压缩最老一轮", [
        "按完整轮次裁剪，",
        "保证 tool_calls 与 tool 结果不被拆散。",
    ])
    # 最近轮次
    y = 164
    b.append(rect(M, y, W - 2 * M, 160, fill=CARD, stroke=LINE, r=14, sw=1.3))
    b.append(txt(M + 22, y + 34, "最近轮次（受 maxRecentTokens 限制）", 18, ACCENT, "600"))
    turns = [("第 1 轮 · 最老", AMBER), ("第 2 轮", ACCENT2), ("第 3 轮 · 最新", GREEN)]
    ty = y + 60
    for label, color in turns:
        b.append(f'<rect x="{M + 22}" y="{ty}" width="64" height="24" rx="6" fill="{color}"/>')
        b.append(txt(M + 32, ty + 18, label.split(" · ")[0], 14, "#FFFFFF", "600"))
        b.append(txt(M + 100, ty + 18, label, 16.5, INK))
        ty += 30
    b.append(arrow(W / 2, y + 164, W / 2, y + 204, color=ACCENT, sw=2, head=8))
    b.append(txt(W / 2 + 14, y + 190, "估算 token 超预算", 16, ACCENT))

    cards = [
        (AMBER, "取出最老一轮 → summarizer", "可调用模型：合并旧摘要 + 新增对话"),
        (ACCENT, "更新 summary，旧轮次从 recent 移除", "摘要是有损压缩，关键事实保留原文/长期记忆"),
        (GREEN, "最新一轮始终保留", "哪怕单轮临时超预算，也不裁掉当前问题"),
    ]
    cy = 390
    for color, title, desc in cards:
        b.append(rect(M, cy, W - 2 * M, 88, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{cy}" width="6" height="88" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, cy + 34, title, 18.5, color, "600"))
        b.append(txt(M + 22, cy + 62, desc, 15.5, SUB))
        cy += 104
    return svg(W, H, b)


# ── 图 3：长期记忆检索 ─────────────────────────────────────
def fig3():
    H = 680
    b, _ = header("长期记忆：写入、检索、再注入", [
        "演示用哈希向量（词面相似度）；",
        "生产环境换真实 Embedding 模型 + 向量库。",
    ])
    cards = [
        (BLUE, "写入 remember(id, text)", "文本 → embedding → 存入内存 KV + 向量表"),
        (ACCENT, "检索 search(query, topK)", "query → embedding → 与每条记忆算余弦 → 取 topK"),
        (AMBER, "注入上下文", "编号 id + 文本放进 <memory>，并声明只是参考数据"),
    ]
    y = 164
    for i, (color, title, desc) in enumerate(cards):
        b.append(rect(M, y, W - 2 * M, 96, fill=CARD, stroke=LINE, r=14, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="96" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 36, title, 19, color, "600"))
        b.append(txt(M + 22, y + 66, desc, 15.5, SUB))
        if i < len(cards) - 1:
            b.append(arrow(W / 2, y + 98, W / 2, y + 116, color=ACCENT2, sw=1.8, head=7))
        y += 124
    b.append(rect(M, 560, W - 2 * M, 76, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 590, "局限：哈希向量只匹配词面，同义词召回差；", 16, AMBER))
    b.append(txt(M + 16, 616, "长时记忆还应支持更新、删除与按用户隔离。", 16, AMBER))
    return svg(W, H, b)


def main():
    FIG_DIR.mkdir(parents=True, exist_ok=True)
    if TMP_DIR.exists():
        shutil.rmtree(TMP_DIR)
    TMP_DIR.mkdir(parents=True)
    figs = {
        "fig1-context-order.svg": fig1(),
        "fig2-rolling-summary.svg": fig2(),
        "fig3-longterm-retrieval.svg": fig3(),
    }
    for name, content in figs.items():
        (FIG_DIR / name).write_text(content, encoding="utf-8")
        (TMP_DIR / name).write_text(content, encoding="utf-8")

    subprocess.run(["node", str(BASE / "render_figs.js"), str(TMP_DIR), str(FIG_DIR)], check=True)

    web = FIG_DIR / "web"
    web.mkdir(exist_ok=True)
    for name in figs:
        png = FIG_DIR / name.replace(".svg", ".png")
        im = Image.open(png).convert("RGB")
        if im.width > 1080:
            im = im.resize((1080, round(1080 * im.height / im.width)), Image.LANCZOS)
        jpg = web / name.replace(".svg", ".jpg")
        im.save(jpg, quality=85)
        print(f"{png.name} -> {im.size} -> {jpg.relative_to(FIG_DIR)}")


if __name__ == "__main__":
    main()
