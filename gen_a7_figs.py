#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 A7 的三张内容配图（手机可读版：560px 竖排画布 -> PNG -> web JPG）。"""
from __future__ import annotations

import math
import shutil
import subprocess
from pathlib import Path

from PIL import Image

BASE = Path(__file__).resolve().parent
FIG_DIR = BASE / "07-多Agent-figs"
TMP_DIR = Path("/tmp/agent-a7-figs-build")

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
        txt(M, 42, "JAVA AGENT · A7", 13, ACCENT, "600", ls=2, family=MONO),
        txt(M, 88, title, 32, INK, "700"),
    ]
    y = 118
    for s in subtitle_lines:
        b.append(txt(M, y, s, 18, SUB))
        y += 24
    return b, y


# ── 图 1：多 Agent 拓扑 ────────────────────────────────────
def fig1():
    H = 690
    b, _ = header("多 Agent 协作：主管 + 专业分工", [
        "主管按卡片选择 Worker；Worker 只处理发给自己的任务；",
        "交接走白名单，成功/失败都记录在轨迹里。",
    ])
    b.append(rect(M, 160, W - 2 * M, 84, fill=CARD, stroke=LINE, r=12, sw=1.3))
    b.append(f'<rect x="{M}" y="160" width="6" height="84" rx="3" fill="{ACCENT}"/>')
    b.append(txt(M + 22, 190, "Supervisor（协调 + 最终回答）", 19.5, ACCENT, "600"))
    b.append(txt(M + 22, 218, "只看卡片、轨迹和结果，不暴露 Worker 私有提示词", 15.5, SUB))

    b.append(arrow(W / 2, 244, W / 2, 274, color=ACCENT2, sw=1.8, head=7))
    b.append(txt(W / 2 + 12, 264, "DELEGATE：主管按卡片委派", 15, SUB))

    def worker(y, color, title, desc):
        b.append(rect(M, y, W - 2 * M, 76, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="76" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 31, title, 19, color, "600"))
        b.append(txt(M + 22, y + 57, desc, 15.5, SUB))

    worker(280, BLUE, "order · 订单核对员", "只核对订单事实；不允许转交")
    worker(370, AMBER, "refund · 退款初审员", "初审；高风险时必须交接给 refund_specialist")
    b.append(arrow(60, 446, 60, 476, color=AMBER, sw=1.8, head=7))
    b.append(txt(80, 467, "HANDOFF（白名单：refund → refund_specialist）", 15, AMBER))
    worker(482, GREEN, "refund_specialist · 退款复核专员", "最终结论与依据；不允许再转交")

    b.append(rect(M, 580, W - 2 * M, 74, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 608, "闸门：maxSteps 调用上限 + 交接白名单 + 循环检测", 15.5, AMBER))
    b.append(txt(M + 16, 634, "失败即停止：保留轨迹与错误原因，不编造最终答案", 15.5, AMBER))
    return svg(W, H, b)


# ── 图 2：消息与轨迹 ──────────────────────────────────────
def fig2():
    H = 660
    b, _ = header("一次协作：消息与轨迹", [
        "AgentMessage 明确 from / to / type / taskId；",
        "TraceEvent 把每一跳记录成可调试的轨迹。",
    ])
    b.append(rect(M, 160, W - 2 * M, 92, fill=CARD, stroke=LINE, r=12, sw=1.3))
    b.append(txt(M + 20, 188, "AgentMessage（协议信封）", 18.5, ACCENT, "600"))
    b.append(txt(M + 20, 214, "id · from · to · type · taskId · content · attributes",
                 14.5, INK, family=MONO))
    b.append(txt(M + 20, 238, "type：DELEGATE / HANDOFF / RESULT / ERROR", 14.5, SUB))

    b.append(rect(M, 270, W - 2 * M, 282, fill=CARD, stroke=LINE, r=12, sw=1.3))
    rows = [
        (BLUE, "1. DELEGATE   supervisor → order", "instruction：核对订单 ORD-1001 的事实"),
        (GREEN, "2. WORKER_DONE   order → supervisor", "订单 ORD-1001：880 元，已发货，有凭证"),
        (BLUE, "3. DELEGATE   supervisor → refund", "instruction：按退款政策初审"),
        (AMBER, "4. HANDOFF   refund → refund_specialist", "instruction：880 元且已发货，请复核"),
        (GREEN, "5. WORKER_DONE   refund_specialist → supervisor", "结论：已发货需收货后走退货流程"),
        (ACCENT, "6. FINAL   supervisor → user", "answer：订单已核对；退款按退货流程办理"),
    ]
    ry = 298
    for i, (color, title, detail) in enumerate(rows):
        b.append(txt(M + 20, ry, title, 15.5, color, "600", family=MONO if False else FONT))
        b.append(txt(M + 44, ry + 19, detail, 14.5, SUB))
        if i < len(rows) - 1:
            b.append(f'<line x1="{M + 20}" y1="{ry + 28}" x2="{W - M - 20}" y2="{ry + 28}" '
                     f'stroke="#F0EDF9" stroke-width="1"/>')
        ry += 42

    b.append(rect(M, 568, W - 2 * M, 66, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 594, "测试场景：6 次模型调用（3 次主管路由 + 3 次 Worker）· 1 次交接",
                 15, AMBER))
    b.append(txt(M + 16, 618, "每多一次委派 / 交接，就多一次模型调用与延迟", 15, AMBER))
    return svg(W, H, b)


# ── 图 3：成本与失败边界 ──────────────────────────────────
def fig3():
    H = 660
    b, _ = header("多 Agent 的代价与失败边界", [
        "每多一个角色或交接，就多一次模型调用；",
        "分工收益要和成本、失败半径一起看。",
    ])
    cards = [
        (BLUE, "成本：调用次数线性增长",
         "主管路由 + 各 Worker 调用；本例 6 次（3 路由 + 3 Worker）"),
        (ACCENT, "延迟：串行叠加 + 上下文搬运",
         "消息只带必要 instruction；不要把完整历史群发给所有 Agent"),
        (RED, "失败：Worker 失败 → 立即 FAILED",
         "未知 Agent、未授权交接、循环、超上限都 fail-fast"),
        (GREEN, "取舍：能少一个 Agent 就少一个",
         "确定性步骤用工作流；单 Agent 能完成就别拆多个角色"),
    ]
    y = 160
    for color, title, desc in cards:
        b.append(rect(M, y, W - 2 * M, 86, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="86" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 34, title, 19, color, "600"))
        b.append(txt(M + 22, y + 64, desc, 15.5, SUB))
        y += 98

    b.append(rect(M, 562, W - 2 * M, 70, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 586, "调试先看轨迹：DELEGATE → HANDOFF → WORKER_DONE/FAILED",
                 14.5, AMBER))
    b.append(txt(M + 16, 612, "每个事件带 taskId；失败保留 ERROR 与原始错误，不静默降级。",
                 15, AMBER))
    return svg(W, H, b)


def main():
    FIG_DIR.mkdir(parents=True, exist_ok=True)
    if TMP_DIR.exists():
        shutil.rmtree(TMP_DIR)
    TMP_DIR.mkdir(parents=True)
    figs = {
        "fig1-multi-agent-topology.svg": fig1(),
        "fig2-message-and-trace.svg": fig2(),
        "fig3-cost-and-failure.svg": fig3(),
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
