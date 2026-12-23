#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 A9 的三张内容配图（手机可读版：560px 竖排画布 -> PNG -> web JPG）。"""
from __future__ import annotations

import math
import shutil
import subprocess
from pathlib import Path

from PIL import Image

BASE = Path(__file__).resolve().parent
FIG_DIR = BASE / "09-安全-figs"
TMP_DIR = Path("/tmp/agent-a9-figs-build")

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
        txt(M, 42, "JAVA AGENT · A9", 13, ACCENT, "600", ls=2, family=MONO),
        txt(M, 88, title, 32, INK, "700"),
    ]
    y = 118
    for s in subtitle_lines:
        b.append(txt(M, y, s, 18, SUB))
        y += 24
    return b, y


# ── 图 1：纵深防御 ────────────────────────────────────────
def fig1():
    H = 690
    b, _ = header("纵深防御：模型不是权限边界", [
        "模型输出只是建议；每一层护栏都要在本地代码强制执行。",
    ])
    layers = [
        (BLUE, "1. 输入隔离：标记不可信内容，扫描注入信号",
         "标签 + 转义是软边界；可疑话术只用于告警与审计"),
        (ACCENT, "2. 最小权限：角色白名单，默认拒绝",
         "AuthorizedTool 本地判定；越权工具不执行，写审计"),
        (AMBER, "3. 审批门：写 / 破坏 / 大额先等人",
         "摘要脱敏；拒绝、异常、空结果一律 fail-closed"),
        (GREEN, "4. 数据脱敏：输出与日志不裸奔",
         "手机、邮箱、证件、API Key 在交给模型前替换"),
        (RED, "5. 命令沙箱：绝对路径白名单 + 无 shell",
         "清环境、限工作目录、超时强杀、输出截断"),
        (ACCENT2, "6. 审计：谁对什么做了什么，为什么",
         "记录主体 / 动作 / 允许与否 / 原因；敏感内容不落明文"),
    ]
    y = 160
    for color, title, desc in layers:
        b.append(rect(M, y, W - 2 * M, 68, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="68" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 29, title, 18, color, "600"))
        b.append(txt(M + 22, y + 54, desc, 15, SUB))
        y += 76
    b.append(rect(M, 624, W - 2 * M, 46, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(W / 2, 653, "模型输出不是授权凭证：allow / deny 必须由本地代码决定。",
                 16, AMBER, "600", anchor="middle"))
    return svg(W, H, b)


# ── 图 2：工具护栏链 ──────────────────────────────────────
def fig2():
    H = 690
    b, _ = header("一次工具调用的护栏链", [
        "失败就返回 ERROR 给模型，工具不执行；",
        "每一步都记审计；审批摘要先脱敏。",
    ])
    b.append(rect(M, 156, W - 2 * M, 48, fill=ACCENT_LIGHT, stroke=LINE, r=10, sw=1.2))
    b.append(txt(W / 2, 186, "模型发起 ToolCall（工具名 + 参数）",
                 17.5, ACCENT, "600", anchor="middle"))

    b.append(arrow(W / 2, 204, W / 2, 222, color=ACCENT2, sw=1.8, head=7))

    cards = [
        (222, 76, BLUE, "AuthorizedTool：角色白名单",
         "未授权 → ERROR + TOOL_DENIED，后续不执行"),
        (312, 84, AMBER, "ApprovalRequiredTool：高危审批",
         "拒绝 / 异常 / 空 → ERROR + APPROVAL_DENIED；摘要已脱敏"),
        (410, 76, GREEN, "MaskingTool：输出脱敏",
         "手机、邮箱、证件、Key → [REDACTED:*]"),
    ]
    for y, h, color, title, desc in cards:
        b.append(rect(M, y, W - 2 * M, h, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="{h}" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 31, title, 19, color, "600"))
        b.append(txt(M + 22, y + 60, desc, 15.5, SUB))

    b.append(arrow(W / 2, 300, W / 2, 310, color=ACCENT2, sw=1.8, head=7))
    b.append(arrow(W / 2, 398, W / 2, 408, color=ACCENT2, sw=1.8, head=7))
    b.append(arrow(W / 2, 488, W / 2, 502, color=ACCENT2, sw=1.8, head=7))

    b.append(rect(M, 504, W - 2 * M, 58, fill="#EAF6F4", stroke="#B9DDD8", r=12, sw=1.3))
    b.append(txt(M + 22, 539, "真实工具执行 → 结果返回模型（已脱敏）", 18.5, GREEN, "600"))

    b.append(rect(M, 578, W - 2 * M, 86, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 606, "例：support 调 export_customer_data → 第 1 关拒绝（不执行）",
                 15, AMBER))
    b.append(txt(M + 16, 632, "refund_order 无审批 → 第 2 关拒；lookup_order 通过并脱敏",
                 15, AMBER))
    b.append(txt(M + 16, 656, "ApprovalGate 失败/空结果也按拒绝处理，不存在“默认通过”。",
                 14.5, AMBER))
    return svg(W, H, b)


# ── 图 3：命令执行边界 ────────────────────────────────────
def fig3():
    H = 700
    b, _ = header("受限命令执行：白名单与超时", [
        "允许的命令是绝对路径白名单；参数逐个传递，",
        "不经过 shell；超时强杀，输出截断。",
    ])
    b.append(rect(M, 154, W - 2 * M, 92, fill=CARD, stroke=LINE, r=12, sw=1.3))
    b.append(txt(M + 20, 182, "输入：command 列表", 18.5, ACCENT, "600"))
    b.append(txt(M + 20, 210, "[\"/bin/echo\", \"hello\", \";\", \"rm\", \"-rf\", \"/\"]",
                 14, INK, family=MONO))
    b.append(txt(M + 20, 234, "分号、管道等只是普通参数，不会变成 shell 命令", 14.5, SUB))

    cards = [
        (266, 92, BLUE, "1. 校验：必须是白名单绝对路径",
         ["相对路径、/bin/sh 等非白名单 → 拒绝且不启动进程",
          "校验发生在 ProcessBuilder.start() 之前"]),
        (378, 92, ACCENT, "2. 启动：ProcessBuilder（无 shell）",
         ["固定受限工作目录；清空环境，仅保留最小 PATH / LANG",
          "参数逐个传入，不拼接命令字符串"]),
        (490, 92, RED, "3. 边界：超时强杀 + 输出截断",
         ["waitFor(timeout) 超时 → destroyForcibly 并抛异常",
          "输出最多保留 maxOutputChars；独立读取线程防管道写满"]),
    ]
    for i, (y, h, color, title, descs) in enumerate(cards):
        b.append(rect(M, y, W - 2 * M, h, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="{h}" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 31, title, 18.5, color, "600"))
        ly = y + 56
        for desc in descs:
            b.append(txt(M + 22, ly, desc, 14.5, SUB))
            ly += 21
    b.append(arrow(W / 2, 246, W / 2, 264, color=ACCENT2, sw=1.7, head=7))
    b.append(arrow(W / 2, 358, W / 2, 376, color=ACCENT2, sw=1.7, head=7))
    b.append(arrow(W / 2, 470, W / 2, 488, color=ACCENT2, sw=1.7, head=7))

    b.append(rect(M, 600, W - 2 * M, 68, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 626, "这不是完整容器沙箱：生产仍需只读 FS、禁网、非 root、", 15.5, AMBER))
    b.append(txt(M + 16, 651, "CPU/内存限制与隔离；不要依赖已废弃的 SecurityManager。", 15.5, AMBER))
    return svg(W, H, b)


def main():
    FIG_DIR.mkdir(parents=True, exist_ok=True)
    if TMP_DIR.exists():
        shutil.rmtree(TMP_DIR)
    TMP_DIR.mkdir(parents=True)
    figs = {
        "fig1-defense-layers.svg": fig1(),
        "fig2-tool-fence.svg": fig2(),
        "fig3-command-sandbox.svg": fig3(),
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
