#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 A1 的三张内容配图（手机可读版：560px 竖排画布 -> PNG -> web JPG）。

适配微信公众号手机端（正文宽约 343–390px）：
  - 逻辑画布宽 560px，缩放约 0.6x 后正文仍有 12–13px
  - 单栏/竖排布局，不再使用三栏并排
  - 正文字号 19–21px，标题 25–32px
"""
from __future__ import annotations

import math
import shutil
import subprocess
from pathlib import Path

from PIL import Image

BASE = Path(__file__).resolve().parent
FIG_DIR = BASE / "01-Agent的本质-figs"
TMP_DIR = Path("/tmp/agent-figs-build")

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


def box_label(cx, cy, label, size=19, fill=INK, weight="500"):
    return txt(cx, cy + size * 0.36, label, size, fill, weight, anchor="middle")


def svg(width, height, body):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" '
            f'viewBox="0 0 {width} {height}"><rect width="{width}" height="{height}" fill="{BG}"/>'
            + "".join(body) + "</svg>")


def header(title, subtitle_lines):
    b = [
        txt(M, 42, "JAVA AGENT · A1", 13, ACCENT, "600", ls=2, family=MONO),
        txt(M, 88, title, 32, INK, "700"),
    ]
    y = 118
    for s in subtitle_lines:
        b.append(txt(M, y, s, 18, SUB))
        y += 24
    return b, y


# ── 图 1：三种形态（竖排三卡） ─────────────────────────────
def fig1():
    H = 960
    b, _ = header("三种形态，差别在控制流", [
        "Agent 多了什么？不是模型更聪明，",
        "而是多了一个“模型决定下一步”的循环。",
    ])

    def card(y, h, color, title, tag):
        b.append(rect(M, y, W - 2 * M, h, fill=CARD, stroke=LINE, r=16))
        b.append(f'<rect x="{M}" y="{y}" width="{W - 2 * M}" height="7" rx="3.5" fill="{color}"/>')
        b.append(txt(M + 20, y + 42, title, 24, color, "700"))
        b.append(txt(M + 20, y + 68, tag, 16.5, SUB))

    def flow_h(y, steps, color, h=46, gap=14):
        n = len(steps)
        x0, total = M + 20, W - 2 * M - 40
        bw = (total - gap * (n - 1)) / n
        for i, label in enumerate(steps):
            x = x0 + i * (bw + gap)
            b.append(rect(x, y, bw, h, fill="#F8F7FC", stroke=LINE, r=10, sw=1.3))
            b.append(box_label(x + bw / 2, y + h / 2, label, 19))
            if i < n - 1:
                b.append(arrow(x + bw + 2, y + h / 2, x + bw + gap - 2, y + h / 2,
                               color=color, sw=1.6, head=6))

    # 普通程序
    card(160, 176, BLUE, "普通程序", "人决定步骤")
    flow_h(248, ["输入", "步骤 1", "步骤 2", "输出"], BLUE)
    b.append(txt(M + 20, 320, "稳定、便宜、可控", 17, FAINT))

    # 单次 LLM
    card(350, 176, AMBER, "单次 LLM", "模型只输出文本")
    flow_h(438, ["Prompt", "模型一次调用", "文本输出"], AMBER)
    b.append(txt(M + 20, 510, "不能查实时数据、不能执行动作", 17, FAINT))

    # Agent 循环
    card(540, 336, ACCENT, "Agent 循环", "模型决定下一步")
    steps = ["用户问题", "模型决策", "工具执行", "结果回填"]
    sx, sw, sh, sgap = M + 20, 360, 42, 12
    sy = 632
    for i, label in enumerate(steps):
        fill = ACCENT_LIGHT if i in (1, 2, 3) else "#F8F7FC"
        stroke = ACCENT if i in (1, 2, 3) else LINE
        tx_color = ACCENT if i in (1, 2, 3) else INK
        b.append(rect(sx, sy + i * (sh + sgap), sw, sh, fill=fill, stroke=stroke, r=10, sw=1.3))
        b.append(box_label(sx + sw / 2, sy + i * (sh + sgap) + sh / 2, label, 19, tx_color))
        if i < len(steps) - 1:
            b.append(arrow(sx + sw / 2, sy + i * (sh + sgap) + sh + 2,
                           sx + sw / 2, sy + (i + 1) * (sh + sgap) - 2, color=ACCENT, sw=1.8, head=7))
    # 从「结果回填」右侧回到「模型决策」右侧
    y4 = sy + 3 * (sh + sgap) + sh / 2
    y2 = sy + 1 * (sh + sgap) + sh / 2
    b.append(f'<path d="M {sx + sw} {y4} C 462 {y4}, 462 {y2}, {sx + sw} {y2}" '
             f'fill="none" stroke="{ACCENT2}" stroke-width="2" stroke-dasharray="5 4"/>')
    b.append(f'<polygon points="{sx + sw},{y2} {sx + sw + 11},{y2 - 6} {sx + sw + 11},{y2 + 6}" '
             f'fill="{ACCENT2}"/>')
    b.append(txt(M + 20, 862, "无 tool_calls → 输出最终回答", 17.5, SUB))

    # 底部公式
    b.append(rect(M, 896, W - 2 * M, 48, fill=ACCENT_LIGHT, stroke="#C9C0EE", r=12, sw=1.3))
    b.append(txt(W / 2, 927, "Agent = 模型（决策）+ 工具（动作）+ 循环（反馈）",
                 18, ACCENT, "600", anchor="middle"))
    return svg(W, H, b)


# ── 图 2：消息序列（竖排时间线） ───────────────────────────
def fig2():
    H = 870
    b, _ = header("一次工具调用的消息序列", [
        "以“17 + 25 等于几？”为例",
        "assistant(tool_calls) 与 tool(tool_call_id) 必须成对出现",
    ])
    rows = [
        (ACCENT, "Agent → 模型", ["system + user + tools"]),
        (AMBER, "模型 → Agent", ["assistant.tool_calls = add()", "id=call_abc"]),
        (BLUE, "Agent → 工具", ["execute(add, {a:17, b:25})"]),
        (GREEN, "工具 → Agent", ["返回 \"42\""]),
        (ACCENT, "Agent → 模型", ["assistant(tool_calls)",
                                  "tool(id=call_abc, content=\"42\")"]),
        (AMBER, "模型 → Agent", ["assistant(\"17 + 25 = 42\")",
                                  "无 tool_calls → 循环结束"]),
    ]
    y = 164
    for i, (color, label, lines) in enumerate(rows, start=1):
        h = 82 if len(lines) == 1 else 114
        b.append(rect(M, y, W - 2 * M, h, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="{h}" rx="3" fill="{color}"/>')
        b.append(f'<circle cx="{M + 32}" cy="{y + 32}" r="15" fill="{color}"/>')
        b.append(txt(M + 32, y + 38, str(i), 17, "#FFFFFF", "700", anchor="middle", family=MONO))
        b.append(txt(M + 56, y + 39, label, 17.5, color, "600"))
        b.append(txt(M + 22, y + 70, lines[0], 20.5, INK))
        if len(lines) > 1:
            b.append(txt(M + 22, y + 100, lines[1], 20.5, INK))
        y += h + 12
    b.append(txt(W / 2, 844, "每一步都把新消息追加进 messages；没有 tool_calls 就结束。",
                 17, FAINT, anchor="middle"))
    return svg(W, H, b)


# ── 图 3：终止与错误路径（竖排卡片） ───────────────────────
def fig3():
    H = 1000
    b, _ = header("循环怎么停、错误怎么回填", [
        "一次响应有三个走向：正常收尾、继续一轮、安全兜底。",
    ])
    cards = [
        (GREEN, "正常结束", [
            "响应的 tool_calls 为空",
            "assistant.content 即最终答案",
            "finish_reason = stop",
        ]),
        (ACCENT, "继续循环", [
            "tool_calls 非空",
            "逐个执行工具",
            "追加 assistant + tool 消息",
            "回到模型，直到给出回答",
        ]),
        (RED, "安全兜底", [
            "步数达到 maxSteps",
            "返回 stoppedByLimit=true",
            "answer = null",
            "防止无限调用与费用失控",
        ]),
        (AMBER, "工具抛异常", [
            "转成 “ERROR: ...” 文本",
            "作为 tool 消息回填，不终止循环",
        ]),
    ]
    y = 140
    for color, title, lines in cards:
        h = 76 + (len(lines) - 1) * 32 + 24
        b.append(rect(M, y, W - 2 * M, h, fill=CARD, stroke=LINE, r=14, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="{h}" rx="3" fill="{color}"/>')
        b.append(txt(M + 26, y + 44, title, 24, color, "700"))
        ty = y + 80
        for ln in lines:
            b.append(f'<circle cx="{M + 30}" cy="{ty - 6}" r="4" fill="{color}"/>')
            b.append(txt(M + 46, ty, ln, 20.5, INK))
            ty += 32
        y += h + 14
    # 底部提醒
    b.append(rect(M, 898, W - 2 * M, 76, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 930, "另：finish_reason = length 表示输出被截断，", 17.5, AMBER))
    b.append(txt(M + 16, 958, "不应把半截答案当成功。", 17.5, AMBER))
    return svg(W, H, b)


def main():
    FIG_DIR.mkdir(parents=True, exist_ok=True)
    if TMP_DIR.exists():
        shutil.rmtree(TMP_DIR)
    TMP_DIR.mkdir(parents=True)
    figs = {
        "fig1-agent-loop.svg": fig1(),
        "fig2-message-sequence.svg": fig2(),
        "fig3-stop-paths.svg": fig3(),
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
