#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 A11 的三张内容配图（手机可读版：560px 竖排画布 -> PNG -> web JPG）。"""
from __future__ import annotations

import math
import shutil
import subprocess
from pathlib import Path

from PIL import Image

BASE = Path(__file__).resolve().parent
FIG_DIR = BASE / "11-框架选型-figs"
TMP_DIR = Path("/tmp/agent-a11-figs-build")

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
        txt(M, 42, "JAVA AGENT · A11", 13, ACCENT, "600", ls=2, family=MONO),
        txt(M, 88, title, 32, INK, "700"),
    ]
    y = 118
    for s in subtitle_lines:
        b.append(txt(M, y, s, 18, SUB))
        y += 24
    return b, y


# ── 图 1：六框架地图 ──────────────────────────────────────
def fig1():
    H = 704
    b, _ = header("六框架地图：你在选哪一层？", [
        "模型 SDK、Agent 框架、图编排是不同层；",
        "先确认 JDK 与团队生态，再谈能力与成本。",
    ])
    cards = [
        (BLUE, "模型 SDK · openai-java 5.10.0 · Java 8+",
         "最薄一层：协议/类型安全；工具循环与记忆自己搭"),
        (ACCENT, "通用框架 · Spring AI 2.1.1 · Java 17+",
         "Spring 生态：ChatClient / Advisor / Tool；绑定 Spring 7"),
        (ACCENT, "通用框架 · LangChain4j 1.25.0 · Java 17+",
         "独立模块化：AiServices / Memory / RAG / Tool 注解"),
        (GREEN, "Agent 平台 · ADK-Java 2.0.1 · Java 17+",
         "code-first Agent/多 Agent/评测；Google 生态依赖重"),
        (RED, "注解 Agent · Embabel 1.5.5 · Java 21+",
         "@Agent/@Action/AchievesGoal；字节码 65，超出 JDK17 基线"),
        (ACCENT2, "图编排 · LangGraph4j 1.9.15 · Java 17+",
         "状态图/检查点；2.0.0-beta3 为预发布，稳定版取 1.9.15"),
    ]
    y = 160
    for color, title, desc in cards:
        b.append(rect(M, y, W - 2 * M, 68, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="68" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 28, title, 17, color, "600"))
        b.append(txt(M + 22, y + 53, desc, 14.5, SUB))
        y += 76
    b.append(rect(M, 628, W - 2 * M, 56, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 652, "版本为 2026-12-22 写作时 Maven Central 稳定版快照；", 14.5, AMBER))
    b.append(txt(M + 16, 674, "升级前重新核对版本、JDK 字节码与依赖冲突。", 14.5, AMBER))
    return svg(W, H, b)


# ── 图 2：选型问题树 ──────────────────────────────────────
def fig2():
    H = 720
    b, _ = header("选型问题树：先排除，再选择", [
        "先排除不兼容与“不该用框架”的场景，",
        "再按团队生态、编排需求与迁移成本选择。",
    ])
    b.append(rect(M, 158, W - 2 * M, 66, fill=ACCENT_LIGHT, stroke=LINE, r=10, sw=1.2))
    b.append(txt(M + 16, 184, "先问：真的需要 Agent 框架吗？", 17.5, ACCENT, "600"))
    b.append(txt(M + 16, 208, "单次调用/确定性流程：先自研小内核 + 模型 SDK", 14.5, SUB))

    cards = [
        (BLUE, "已有 Spring Boot 体系 → Spring AI 2.1.1",
         "核对 Spring Framework 7/Boot 版本线与依赖树"),
        (ACCENT, "独立于 Spring、要 RAG/记忆/工具 → LangChain4j 1.25.0",
         "Jackson 2.23 等依赖升级要核对"),
        (GREEN, "要 Google 生态/多 Agent/评测约定 → ADK-Java 2.0.1",
         "接受 Google Cloud/Anthropic/MCP 等重依赖"),
        (ACCENT2, "核心是显式流程/可恢复状态 → LangGraph4j 1.9.15",
         "只是编排层：模型/工具/记忆仍需自己接"),
        (RED, "已升级 JDK 21、接受 Kotlin/Spring 注解 → Embabel 1.5.5",
         "JDK 17 基线不可运行；先评估升级与团队学习成本"),
    ]
    y = 240
    for color, title, desc in cards:
        b.append(rect(M, y, W - 2 * M, 72, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="72" rx="3" fill="{color}"/>')
        b.append(txt(M + 20, y + 27, title, 15.8, color, "600"))
        b.append(txt(M + 20, y + 52, desc, 14.2, SUB))
        y += 80
    b.append(rect(M, 648, W - 2 * M, 56, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 672, "所有候选先过三关：JDK 版本、依赖冲突、", 14.5, AMBER))
    b.append(txt(M + 16, 694, "A8 评测回归与迁移成本。", 14.5, AMBER))
    return svg(W, H, b)


# ── 图 3：迁移边界 ────────────────────────────────────────
def fig3():
    H = 668
    b, _ = header("迁移边界：业务只依赖自己的 Port", [
        "框架只出现在 Adapter/Config；换框架或升版本，",
        "改边界内代码，先过 A8 评测回归再切流量。",
    ])
    cards = [
        (BLUE, "业务层（稳定）：Agent、工具、权限、评测",
         "只依赖自己的 Port 与领域模型，不 import 框架包"),
        (ACCENT, "Adapter 层（可替换）：Port ↔ 框架类型",
         "SpringAiBridge / LangChain4jBridge / OpenAiJavaBridge ..."),
        (GREEN, "框架与运行时（可替换）：SDK / 模型 / Agent 运行时",
         "openai-java / Spring AI / LangChain4j / ADK / LangGraph4j"),
        (AMBER, "迁移步骤：影子流量 → A8 回归 → 灰度 → 删旧适配器",
         "一次只换一个 Port，保留开关与回滚路径"),
    ]
    y = 160
    for i, (color, title, desc) in enumerate(cards):
        b.append(rect(M, y, W - 2 * M, 84, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="84" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 31, title, 17.2, color, "600"))
        b.append(txt(M + 22, y + 58, desc, 14.2, SUB))
        if i < len(cards) - 1:
            b.append(arrow(W / 2, y + 86, W / 2, y + 96, color=ACCENT2, sw=1.7, head=7))
        y += 96
    b.append(rect(M, 548, W - 2 * M, 62, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 572, "没有评测与可观测的迁移只是换语法；", 14.5, AMBER))
    b.append(txt(M + 16, 595, "没有边界的引入，会变成永久改造。", 14.5, AMBER))
    return svg(W, H, b)


def main():
    FIG_DIR.mkdir(parents=True, exist_ok=True)
    if TMP_DIR.exists():
        shutil.rmtree(TMP_DIR)
    TMP_DIR.mkdir(parents=True)
    figs = {
        "fig1-framework-landscape.svg": fig1(),
        "fig2-framework-decision.svg": fig2(),
        "fig3-migration-boundary.svg": fig3(),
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
