#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 A5 的三张内容配图（手机可读版：560px 竖排画布 -> PNG -> web JPG）。"""
from __future__ import annotations

import math
import shutil
import subprocess
from pathlib import Path

from PIL import Image

BASE = Path(__file__).resolve().parent
FIG_DIR = BASE / "05-规划与反思-figs"
TMP_DIR = Path("/tmp/agent-a5-figs-build")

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
        txt(M, 42, "JAVA AGENT · A5", 13, ACCENT, "600", ls=2, family=MONO),
        txt(M, 88, title, 32, INK, "700"),
    ]
    y = 118
    for s in subtitle_lines:
        b.append(txt(M, y, s, 18, SUB))
        y += 24
    return b, y


# ── 图 1：Plan-and-Execute 流程 ──────────────────────────────
def fig1():
    H = 680
    b, _ = header("先规划，再执行，再反思", [
        "Plan-and-Execute：把长任务拆成步骤；",
        "Reflection：交付前评审，按问题修订。",
    ])
    b.append(rect(M, 160, W - 2 * M, 46, fill=ACCENT_LIGHT, stroke=LINE, r=10, sw=1.2))
    b.append(txt(W / 2, 190, "共享预算：模型次数 · 工具次数 · token",
                 17.5, ACCENT, "600", anchor="middle"))

    cards = [
        (ACCENT, "1. Planner：输出 1–8 步计划", "只输出 JSON；解析失败明确报错"),
        (BLUE, "2. 逐步执行：每步一个 GuardedAgent", "共享预算；每步独立 LoopDetector"),
        (GREEN, "3. 汇总草稿：只根据步骤结果", "结果不足要说明缺少什么，不要编造"),
        (AMBER, "4. 反思评审：通过才交付", "未通过按 issues 修订，最多 maxRevisions 次"),
    ]
    y = 226
    for i, (color, title, desc) in enumerate(cards):
        b.append(rect(M, y, W - 2 * M, 76, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="76" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 32, title, 19.5, color, "600"))
        b.append(txt(M + 22, y + 59, desc, 15.5, SUB))
        if i < len(cards) - 1:
            b.append(arrow(W / 2, y + 78, W / 2, y + 94, color=ACCENT2, sw=1.8, head=7))
        y += 100
    b.append(rect(M, 636, W - 2 * M, 34, fill="#FFF8EE", stroke="#E8C9A0", r=9, sw=1.1))
    b.append(txt(W / 2, 659, "ReAct 是单步内边想边做；Plan 让步骤边界清晰、可停可查。",
                 16.5, AMBER, "600", anchor="middle"))
    return svg(W, H, b)


# ── 图 2：预算与死循环闸门 ─────────────────────────────────
def fig2():
    H = 660
    b, _ = header("预算与死循环：四道闸门", [
        "模型调用、工具调用前先检查；",
        "命中就停止并返回原因，不静默重试。",
    ])
    cards = [
        (BLUE, "1. 模型调用超限 → MODEL_CALL_LIMIT", "每轮模型调用前检查 maxModelCalls 与 token"),
        (AMBER, "2. token 预算超限 → TOKEN_BUDGET", "用 A3 TokenEstimator 估算当前 messages，超额不发出请求"),
        (GREEN, "3. 工具调用超限 → TOOL_CALL_LIMIT", "每次执行工具前检查 maxToolCalls"),
        (RED, "4. 重复调用 → LOOP_DETECTED", "同一工具 + 去空白参数重复达到阈值即停止"),
    ]
    y = 164
    for color, title, desc in cards:
        b.append(rect(M, y, W - 2 * M, 84, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="84" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 34, title, 18.5, color, "600"))
        b.append(txt(M + 22, y + 62, desc, 15.5, SUB))
        y += 96
    b.append(rect(M, 562, W - 2 * M, 62, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 590, "停止原因是结构化 enum，调用方可决定：", 16.5, AMBER))
    b.append(txt(M + 16, 614, "重试、降级、扩大预算，或向用户确认。", 16.5, AMBER))
    return svg(W, H, b)


# ── 图 3：反思评审与修订 ───────────────────────────────────
def fig3():
    H = 640
    b, _ = header("反思评审：先检查，再交付", [
        "评审与修订都计一次模型调用；",
        "最多修订 maxRevisions 次。",
    ])
    cards = [
        (BLUE, "1. 草稿回答", "来自规划执行汇总（或上层 Agent）"),
        (ACCENT, "2. 评审（Reflector）", "检查目标、证据、遗漏与编造；passed=true 立即返回"),
        (AMBER, "3. 未通过 → 修订", "把 issues + 证据交给模型重写，最多 maxRevisions 次"),
        (GREEN, "4. 再次评审", "通过则交付；未通过则返回当前回答与遗留问题"),
    ]
    y = 164
    for i, (color, title, desc) in enumerate(cards):
        b.append(rect(M, y, W - 2 * M, 74, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="74" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 31, title, 19.5, color, "600"))
        b.append(txt(M + 22, y + 57, desc, 15.5, SUB))
        if i < len(cards) - 1:
            b.append(arrow(W / 2, y + 76, W / 2, y + 92, color=ACCENT2, sw=1.8, head=7))
        y += 98

    b.append(rect(M, 560, W - 2 * M, 64, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 585, "评审输出无法解析 → fail-closed（按未通过处理）", 16.5, AMBER))
    b.append(txt(M + 16, 608, "到达修订上限仍不通过：返回当前回答并暴露遗留 issues", 16.5, AMBER))
    return svg(W, H, b)


def main():
    FIG_DIR.mkdir(parents=True, exist_ok=True)
    if TMP_DIR.exists():
        shutil.rmtree(TMP_DIR)
    TMP_DIR.mkdir(parents=True)
    figs = {
        "fig1-plan-execute.svg": fig1(),
        "fig2-budget-loop.svg": fig2(),
        "fig3-reflection.svg": fig3(),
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
