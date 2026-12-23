#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 A13 的三张内容配图（手机可读版：560px 竖排画布 -> PNG -> web JPG）。"""
from __future__ import annotations

import math
import shutil
import subprocess
from pathlib import Path

from PIL import Image

BASE = Path(__file__).resolve().parent
FIG_DIR = BASE / "13-Frontier-figs"
TMP_DIR = Path("/tmp/agent-a13-figs-build")

BG, CARD, INK, SUB = "#F5F3FF", "#FFFFFF", "#1F1A3D", "#5B5575"
LINE, ACCENT, ACCENT2 = "#DDD8F0", "#4B3F9E", "#7C6BD6"
GREEN, AMBER, RED, BLUE = "#0F6E66", "#A85B0A", "#A32B2B", "#2A4F8F"
FONT = "PingFang SC, Hiragino Sans GB, sans-serif"
MONO = "Menlo, Consolas, monospace"
W, M = 560, 24


def esc(s: str) -> str:
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")


def txt(x, y, s, size=18, fill=INK, weight="400", anchor="start", family=FONT, ls=0):
    extra = f' letter-spacing="{ls}"' if ls else ""
    return (f'<text x="{x}" y="{y}" font-family="{family}" font-size="{size}" '
            f'fill="{fill}" font-weight="{weight}" text-anchor="{anchor}"{extra}>{esc(s)}</text>')


def rect(x, y, w, h, fill=CARD, stroke=LINE, r=12, sw=1.5):
    return (f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{r}" '
            f'fill="{fill}" stroke="{stroke}" stroke-width="{sw}"/>')


def svg(height, body):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{height}" '
            f'viewBox="0 0 {W} {height}"><rect width="{W}" height="{height}" fill="{BG}"/>'
            + "".join(body) + "</svg>")


def header(title, subtitles):
    b = [
        txt(M, 42, "JAVA AGENT · A13", 13, ACCENT, "600", ls=2, family=MONO),
        txt(M, 88, title, 31, INK, "700"),
    ]
    y = 118
    for line in subtitles:
        b.append(txt(24, y, line, 18, SUB))
        y += 24
    return b


# ── 图 1：三种协议，三个边界 ───────────────────────────────
def fig1():
    H = 700
    b = header("三种协议，三个边界", [
        "MCP 接工具，A2A 接 Agent，AG-UI 接用户界面。",
        "名字相近，但消息模型、职责与边界并不相同。",
    ])
    cards = [
        (ACCENT, "MCP · 工具与上下文协议",
         ["Agent ↔ 工具/数据：initialize、tools/list、tools/call",
          "JSON-RPC 形状；执行错误放 isError，协议错误放 error"]),
        (BLUE, "A2A · Agent 间协作协议",
         ["Agent ↔ Agent：任务、消息、产物、input-required 往返",
          "规范提供多种协议绑定；本篇用状态机演示操作语义"]),
        (GREEN, "AG-UI · Agent 与用户界面协议",
         ["Agent ↔ UI：RUN / TEXT / TOOL 事件流（SSE）",
          "事件是增量事实；回放拼出文本、工具参数与状态"]),
        (AMBER, "组合方式：各管一层，不要混用",
         ["MCP 给工具，A2A 找/调远端 Agent，AG-UI 把过程给用户",
          "同用 JSON-RPC / SSE 思想，但职责与契约不同"]),
    ]
    y = 160
    for color, title, lines in cards:
        b.append(rect(M, y, W - 2 * M, 94, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="94" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 28, title, 17.4, color, "600"))
        b.append(txt(M + 22, y + 53, lines[0], 14.3, SUB))
        b.append(txt(M + 22, y + 74, lines[1], 14.3, SUB))
        y += 104
    b.append(rect(M, 586, W - 2 * M, 64, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 611, "协议解决“怎么连”；它不替你解决权限、审批、回滚与评测。",
                 14.6, AMBER))
    b.append(txt(M + 16, 636, "选协议看边界与生态；示例只演示形状，不冒充完整实现。",
                 14.6, AMBER))
    return svg(H, b)


# ── 图 2：Computer Use 动作闭环与护栏 ──────────────────────
def fig2():
    H = 712
    b = header("Computer Use 的动作闭环与护栏", [
        "截屏 → 模型提议动作 → 本地校验/审批 → 执行 → 新截屏。",
        "多模态给输入；坐标映射、白名单与隔离守住动作边界。",
    ])
    cards = [
        (BLUE, "1. 截屏 + 多模态输入",
         "image_url + text content parts；关注尺寸、隐私与成本"),
        (ACCENT, "2. 模型输出动作",
         "click(x,y) / type / key / wait；输出的是网格坐标，不是真实像素"),
        (AMBER, "3. 本地校验与映射",
         "网格范围 → 屏幕像素；文本长度/控制字符；按键组合白名单"),
        (RED, "4. 隔离与审批",
         "高危动作审批；专用 VM/账户、可中断循环、步数/超时上限与审计"),
        (GREEN, "5. 执行与观察反馈",
         "执行动作 → 新截图回灌；失败/越界也作为观察结果返回模型"),
        (ACCENT2, "6. 验收：结果 + 护栏",
         "浏览器任务看最终状态（如 WebArena）；离线测试守住越界与危险输入"),
    ]
    y = 160
    for color, title, desc in cards:
        b.append(rect(M, y, W - 2 * M, 68, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="68" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 28, title, 17.2, color, "600"))
        b.append(txt(M + 22, y + 53, desc, 14.3, SUB))
        y += 76
    b.append(rect(M, 624, W - 2 * M, 64, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 649, "屏幕内容是模型输入，不是可信指令；坐标越界、危险按键与",
                 14.6, AMBER))
    b.append(txt(M + 16, 674, "超长输入必须在本地被拒绝；生产还要 VM 隔离与人工审批。",
                 14.6, AMBER))
    return svg(H, b)


# ── 图 3：三个基准，三种能力 ───────────────────────────────
def fig3():
    H = 700
    b = header("三个基准，三种能力", [
        "SWE-bench / τ-bench / WebArena 测的不是同一件事。",
        "先问测什么、怎么判、哪类偏差，再看分数。",
    ])
    cards = [
        (BLUE, "SWE-bench Verified：真实仓库修复",
         ["测：GitHub issue → 补丁（以 Python 开源仓库为主）",
          "判：resolve rate，补丁通过目标测试；多次采样可报 pass@k",
          "限：测试 harness 与污染风险；不测产品、权限与多轮协作"]),
        (AMBER, "τ-bench：工具-用户多轮交互",
         ["测：模拟用户 + 工具 API + 领域政策（零售、航空等）",
          "判：任务成功率 + pass^k（多次独立尝试全部成功的可靠性）",
          "限：模拟用户有偏差；领域/任务集有限；政策与工具会演进"]),
        (GREEN, "WebArena：真实 Web 应用任务",
         ["测：自托管应用（电商、论坛、代码托管、CMS、地图等）",
          "判：任务成功率（按功能正确性/执行结果验证）",
          "限：环境搭建/运行成本高；任务集固定；纯视觉/桌面覆盖有限"]),
    ]
    y = 160
    for color, title, lines in cards:
        b.append(rect(M, y, W - 2 * M, 104, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="104" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 27, title, 17.0, color, "600"))
        b.append(txt(M + 22, y + 51, lines[0], 14.2, SUB))
        b.append(txt(M + 22, y + 72, lines[1], 14.2, SUB))
        b.append(txt(M + 22, y + 93, lines[2], 14.2, SUB))
        y += 114
    b.append(rect(M, 510, W - 2 * M, 158, fill=CARD, stroke=LINE, r=12, sw=1.3))
    b.append(txt(M + 22, 542, "读分数前先问四件事", 17.4, INK, "600"))
    b.append(txt(M + 22, 574, "1. pass@1 还是多次采样？pass@k ≠ pass^k。", 14.6, SUB))
    b.append(txt(M + 22, 600, "2. 哪版 harness、工具集与基线？分数可比吗？", 14.6, SUB))
    b.append(txt(M + 22, 626, "3. 有没有数据污染？能否用私有任务集复核？", 14.6, SUB))
    b.append(txt(M + 22, 652, "4. 成本、延迟、失败模式与人工接管率如何？", 14.6, SUB))
    return svg(H, b)


def main():
    FIG_DIR.mkdir(parents=True, exist_ok=True)
    if TMP_DIR.exists():
        shutil.rmtree(TMP_DIR)
    TMP_DIR.mkdir(parents=True)
    figs = {
        "fig1-protocol-layers.svg": fig1(),
        "fig2-computer-use-loop.svg": fig2(),
        "fig3-benchmarks.svg": fig3(),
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
