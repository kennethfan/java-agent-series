#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 A2 的三张内容配图（手机可读版：560px 竖排画布 -> PNG -> web JPG）。

配色与 A1 一致：靛蓝紫（主色 #4B3F9E，浅底 #F5F3FF）。
"""
from __future__ import annotations

import math
import shutil
import subprocess
from pathlib import Path

from PIL import Image

BASE = Path(__file__).resolve().parent
FIG_DIR = BASE / "02-工具系统-figs"
TMP_DIR = Path("/tmp/agent-a2-figs-build")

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
        txt(M, 42, "JAVA AGENT · A2", 13, ACCENT, "600", ls=2, family=MONO),
        txt(M, 88, title, 32, INK, "700"),
    ]
    y = 118
    for s in subtitle_lines:
        b.append(txt(M, y, s, 18, SUB))
        y += 24
    return b, y


# ── 图 1：工具来源与注册 ───────────────────────────────────
def fig1():
    H = 630
    b, _ = header("工具从哪来：三种来源，一个注册表", [
        "模型看到的不是 Java 类，",
        "而是统一的工具声明：name / description / parameters。",
    ])

    sources = [
        (160, "手写 Tool（A1）", "Tool 接口 + 手写 Schema", BLUE),
        (258, "@AgentTool（A2）", "注解 → Schema + 参数校验", ACCENT),
        (356, "MCP tools/list（A2 初探）", "name / inputSchema 描述", AMBER),
    ]
    for y, title, sub, color in sources:
        b.append(rect(M, y, 276, 84, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="84" rx="3" fill="{color}"/>')
        b.append(txt(M + 20, y + 34, title, 19.5, color, "600"))
        b.append(txt(M + 20, y + 62, sub, 15.5, SUB))
        b.append(arrow(M + 278, y + 42, 336, y + 42, color=color, sw=1.8, head=8))

    # 注册表
    rx, ry, rw, rh = 340, 190, 196, 220
    b.append(rect(rx, ry, rw, rh, fill=CARD, stroke="#C9C0EE", r=14, sw=1.5))
    b.append(txt(rx + 18, ry + 42, "ToolRegistry", 18, ACCENT, "600", family=MONO))
    b.append(txt(rx + 18, ry + 80, "统一注册与执行", 17, INK, "600"))
    b.append(txt(rx + 18, ry + 118, "参数校验", 16, SUB))
    b.append(txt(rx + 18, ry + 148, "副作用分级", 16, SUB))
    b.append(txt(rx + 18, ry + 178, "并行 / 串行", 16, SUB))

    # 输出
    oy = 466
    b.append(rect(M, oy, W - 2 * M, 88, fill=ACCENT_LIGHT, stroke="#C9C0EE", r=12, sw=1.3))
    b.append(txt(M + 20, oy + 34, "发给模型的 tools[]", 20, ACCENT, "600"))
    b.append(txt(M + 20, oy + 66, "{ name, description, parameters }", 18, INK, family=MONO))
    b.append(arrow(rx + rw / 2, ry + rh + 2, rx + rw / 2, oy - 4, color=ACCENT, sw=2, head=8))

    b.append(txt(W / 2, 596, "来源不同，模型看到的接口相同。", 17.5, FAINT, anchor="middle"))
    return svg(W, H, b)


# ── 图 2：参数校验流水线 ───────────────────────────────────
def fig2():
    H = 680
    b, _ = header("一次工具调用的校验流水线", [
        "模型给的是 JSON 字符串，",
        "本地把它变成可调用的 Java 参数。",
    ])
    steps = [
        "readTree：arguments 是 JSON 字符串",
        "未知字段 → 直接拒绝（抓出参数名写错）",
        "必填参数缺失 → 明确报错",
        "类型转换：严格匹配，不做隐式转换",
        "枚举取值校验（可选项写进报错）",
        "反射调用方法 → 结果序列化 → 截断回填",
    ]
    y = 164
    for i, text in enumerate(steps, start=1):
        h = 56
        b.append(rect(M, y, W - 2 * M, h, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<circle cx="{M + 28}" cy="{y + 28}" r="15" fill="{ACCENT}"/>')
        b.append(txt(M + 28, y + 34, str(i), 17, "#FFFFFF", "700", anchor="middle", family=MONO))
        b.append(txt(M + 56, y + 35, text, 18.5, INK))
        if i < len(steps):
            b.append(arrow(M + 28, y + h + 2, M + 28, y + h + 10, color=ACCENT2, sw=1.6, head=6))
        y += h + 12

    b.append(rect(M, 580, W - 2 * M, 66, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 608, "校验失败 → 变成 ERROR: ... 文本", 17.5, AMBER, "600"))
    b.append(txt(M + 16, 634, "作为 tool 消息回填，让模型自己改参数", 16.5, AMBER))
    return svg(W, H, b)


# ── 图 3：并行与串行 ───────────────────────────────────────
def fig3():
    H = 620
    b, _ = header("并行还是串行：一条保守规则", [
        "安全优先：不确定就串行。",
    ])
    blocks = [
        (160, ACCENT, "可以并行", [
            "条件：整批都是只读 + 幂等，且 > 1 个",
            "同时执行，缩短总等待时间",
            "结果按输入顺序回填",
        ]),
        (356, AMBER, "整批串行", [
            "条件：混入写操作 / 未知工具 / 非幂等",
            "避免写操作之间的依赖竞态",
            "整批按输入顺序执行",
        ]),
    ]
    for y, color, title, lines in blocks:
        h = 176
        b.append(rect(M, y, W - 2 * M, h, fill=CARD, stroke=LINE, r=14, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="{h}" rx="3" fill="{color}"/>')
        b.append(txt(M + 26, y + 42, title, 24, color, "700"))
        ty = y + 82
        for line in lines:
            b.append(f'<circle cx="{M + 30}" cy="{ty - 6}" r="4" fill="{color}"/>')
            b.append(txt(M + 46, ty, line, 19, INK))
            ty += 34

    b.append(rect(M, 552, W - 2 * M, 46, fill=ACCENT_LIGHT, stroke="#C9C0EE", r=10, sw=1.2))
    b.append(txt(W / 2, 581, "写操作、未知工具、非幂等工具 → 保持串行",
                 18, ACCENT, "600", anchor="middle"))
    return svg(W, H, b)


def main():
    FIG_DIR.mkdir(parents=True, exist_ok=True)
    if TMP_DIR.exists():
        shutil.rmtree(TMP_DIR)
    TMP_DIR.mkdir(parents=True)
    figs = {
        "fig1-tool-sources.svg": fig1(),
        "fig2-validation-pipeline.svg": fig2(),
        "fig3-parallel-decision.svg": fig3(),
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
