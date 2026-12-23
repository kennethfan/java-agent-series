#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 A4 的三张内容配图（手机可读版：560px 竖排画布 -> PNG -> web JPG）。"""
from __future__ import annotations

import math
import shutil
import subprocess
from pathlib import Path

from PIL import Image

BASE = Path(__file__).resolve().parent
FIG_DIR = BASE / "04-RAG-figs"
TMP_DIR = Path("/tmp/agent-a4-figs-build")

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
        txt(M, 42, "JAVA AGENT · A4", 13, ACCENT, "600", ls=2, family=MONO),
        txt(M, 88, title, 32, INK, "700"),
    ]
    y = 118
    for s in subtitle_lines:
        b.append(txt(M, y, s, 18, SUB))
        y += 24
    return b, y


# ── 图 1：RAG 两条链路 ─────────────────────────────────────
def fig1():
    H = 760
    b, _ = header("RAG 的两条链路：索引与查询", [
        "离线：切片、Embedding、入库；",
        "在线：召回、重排、带引用回答。",
    ])

    def section(y, title, color, fill):
        b.append(rect(M, y, W - 2 * M, 40, fill=fill, stroke=LINE, r=10, sw=1.2))
        b.append(txt(M + 18, y + 27, title, 18.5, color, "600"))

    def step(y, num, text, color):
        b.append(rect(M, y, W - 2 * M, 48, fill=CARD, stroke=LINE, r=10, sw=1.2))
        b.append(f'<circle cx="{M + 28}" cy="{y + 24}" r="14" fill="{color}"/>')
        b.append(txt(M + 28, y + 30, str(num), 16, "#FFFFFF", "700", anchor="middle", family=MONO))
        b.append(txt(M + 54, y + 31, text, 18.5, INK))

    section(160, "离线索引（一次性 / 增量更新）", ACCENT, ACCENT_LIGHT)
    step(210, 1, "读取文档：id + 标题 + 正文", ACCENT)
    step(268, 2, "切分 chunk：长度上限 + 边界回退 + overlap", ACCENT)
    step(326, 3, "Embedding → 写入向量库", ACCENT)

    section(400, "在线查询（每次提问）", GREEN, "#EAF6F4")
    step(450, 4, "问题 → Embedding → 余弦召回 topK", GREEN)
    step(508, 5, "Rerank：按查询相关性重新排序", GREEN)
    step(566, 6, "拼上下文：资料 [1] … [n]", GREEN)
    step(624, 7, "模型回答 → 校验引用编号", GREEN)

    b.append(rect(M, 700, W - 2 * M, 44, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(W / 2, 728, "回答必须带 [n] 引用；越界引用由本地代码校验。",
                 17, AMBER, "600", anchor="middle"))
    return svg(W, H, b)


# ── 图 2：切分与 overlap ───────────────────────────────────
def fig2():
    H = 650
    b, _ = header("切分：长度、边界与重叠", [
        "块太大召回不准，块太小丢上下文；",
        "overlap 防止关键句被切断。",
    ])

    # 原始文档
    b.append(rect(M, 160, W - 2 * M, 100, fill=CARD, stroke=LINE, r=12, sw=1.3))
    b.append(txt(M + 20, 190, "原始文档", 18, ACCENT, "600"))
    b.append(txt(M + 20, 220, "订单支付后 7 天内且未发货可申请退款。", 16.5, INK))
    b.append(txt(M + 20, 246, "已发货订单需在收货后走退货流程。", 16.5, INK))

    b.append(arrow(60, 264, 60, 298, color=ACCENT, sw=2, head=8))
    b.append(txt(80, 286, "DocumentChunker(maxChars, overlap)", 15.5, SUB, family=MONO))

    # 两个 chunk 的示意
    cy = 314
    b.append(rect(M, cy, W - 2 * M, 222, fill=CARD, stroke=LINE, r=14, sw=1.3))
    b.append(txt(M + 20, cy + 30, "chunk #0", 18, ACCENT, "600", family=MONO))
    b.append(txt(M + 20, cy + 60, "订单支付后 7 天内且未发货可申请退款。", 17, INK))
    b.append(txt(M + 20, cy + 88, "已发货订单需在收货后走退货流程。", 17, AMBER))
    b.append(f'<line x1="{M + 20}" y1="{cy + 110}" x2="{W - M - 20}" y2="{cy + 110}" stroke="{LINE}" stroke-width="1"/>')
    b.append(txt(M + 20, cy + 140, "chunk #1", 18, GREEN, "600", family=MONO))
    b.append(txt(M + 20, cy + 170, "已发货订单需在收货后走退货流程。", 17, AMBER))
    b.append(txt(M + 20, cy + 198, "退款审核通过后 3 个工作日内原路退回。", 17, INK))

    b.append(txt(M + 16, 576, "橙色 = 相邻 chunk 的重叠内容（overlap）", 16.5, AMBER))
    b.append(txt(M + 16, 610, "优先在句号 / 换行处回退；块大小与 overlap 用评测调整。", 16.5, SUB))
    return svg(W, H, b)


# ── 图 3：召回、重排与引用 ─────────────────────────────────
def fig3():
    H = 660
    b, _ = header("召回、重排与引用校验", [
        "召回不是越多越好；",
        "送进上下文的片段，要编号、可追溯。",
    ])
    cards = [
        (BLUE, "1. 召回：向量相似度取 topK（如 5 条）", "可能包含语义相近但不相关的片段"),
        (ACCENT, "2. 重排：按查询相关性重新排序", "可用 Cross-Encoder 或关键词覆盖；只保留 topN"),
        (GREEN, "3. 编号注入：资料 [1] … [n]", "prompt 明确：只能依据资料，并标注引用"),
        (AMBER, "4. 回答 → 校验引用编号", "有效引用 / 越界引用；越界可重问或拒答"),
    ]
    y = 164
    for color, title, desc in cards:
        b.append(rect(M, y, W - 2 * M, 84, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="84" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 34, title, 19, color, "600"))
        b.append(txt(M + 22, y + 62, desc, 15.5, SUB))
        y += 96
    b.append(rect(M, 562, W - 2 * M, 64, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 590, "召回率与上下文成本需要权衡；", 16.5, AMBER))
    b.append(txt(M + 16, 616, "引用校验只能查格式，不能证明事实正确。", 16.5, AMBER))
    return svg(W, H, b)


def main():
    FIG_DIR.mkdir(parents=True, exist_ok=True)
    if TMP_DIR.exists():
        shutil.rmtree(TMP_DIR)
    TMP_DIR.mkdir(parents=True)
    figs = {
        "fig1-rag-pipeline.svg": fig1(),
        "fig2-chunking.svg": fig2(),
        "fig3-retrieval-citations.svg": fig3(),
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
