#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 A6 的三张内容配图（手机可读版：560px 竖排画布 -> PNG -> web JPG）。"""
from __future__ import annotations

import math
import shutil
import subprocess
from pathlib import Path

from PIL import Image

BASE = Path(__file__).resolve().parent
FIG_DIR = BASE / "06-工作流-vs-自主Agent-figs"
TMP_DIR = Path("/tmp/agent-a6-figs-build")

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
        txt(M, 42, "JAVA AGENT · A6", 13, ACCENT, "600", ls=2, family=MONO),
        txt(M, 88, title, 32, INK, "700"),
    ]
    y = 118
    for s in subtitle_lines:
        b.append(txt(M, y, s, 18, SUB))
        y += 24
    return b, y


def card(b, y, h, title, lines, color, fill=CARD, title_size=19.5,
         line_size=15.5, line_gap=22):
    b.append(rect(M, y, W - 2 * M, h, fill=fill, stroke=LINE, r=12, sw=1.3))
    b.append(f'<rect x="{M}" y="{y}" width="6" height="{h}" rx="3" fill="{color}"/>')
    b.append(txt(M + 22, y + 32, title, title_size, color, "600"))
    ly = y + 58
    for line in lines:
        b.append(txt(M + 22, ly, line, line_size, SUB))
        ly += line_gap


# ── 图 1：工作流 vs 自主 Agent 的选择 ───────────────────────
def fig1():
    H = 690
    b, _ = header("该用工作流，还是自主 Agent？", [
        "可枚举的步骤优先用工作流；",
        "只有不确定的局部才交给模型。",
    ])
    b.append(rect(M, 160, W - 2 * M, 60, fill=ACCENT_LIGHT, stroke=LINE, r=12, sw=1.3))
    b.append(txt(W / 2, 197, "先问：步骤能预先枚举吗？", 21, ACCENT, "700", anchor="middle"))

    card(b, 240, 112, "能 → 工作流 / 图编排", [
        "确定性规则、显式路由、人工审批节点、断点续跑",
        "可审计、可重放、成本可控",
    ], GREEN)
    card(b, 370, 112, "不能 → 自主 Agent（ReAct）", [
        "开放环境里探索，模型动态决定下一步",
        "用预算、死循环检测、反思兜底（A5）",
    ], AMBER)
    card(b, 500, 110, "混合更常见：工作流骨架 + 节点内 Agent", [
        "步骤固定：验证 → 规则 → AI 摘要 → 人工 → 执行",
        "不确定性收在单个步骤，流程仍可暂停、可恢复",
    ], ACCENT)
    b.append(txt(M + 12, 646, "本示例：规则直接处理大部分申请，只有中间路径用 AI + 人工。",
                 16, AMBER))
    return svg(W, H, b)


# ── 图 2：退款审批工作流 ───────────────────────────────────
def fig2():
    H = 780
    b, _ = header("确定性优先的退款工作流", [
        "低风险自动通过，不合规直接拒绝；",
        "只有中间路径用 AI + 人工。",
    ])
    b.append(rect(M, 160, W - 2 * M, 68, fill=CARD, stroke=LINE, r=12, sw=1.3))
    b.append(f'<rect x="{M}" y="160" width="6" height="68" rx="3" fill="{BLUE}"/>')
    b.append(txt(M + 22, 190, "1. validate：参数校验", 19, BLUE, "600"))
    b.append(txt(M + 22, 214, "参数非法 → reject（确定性拒绝）", 15.5, SUB))

    b.append(arrow(W / 2, 230, W / 2, 258, color=ACCENT2, sw=1.8, head=7))
    b.append(txt(W / 2 + 12, 249, "合法", 15.5, SUB))

    b.append(rect(M, 262, W - 2 * M, 68, fill=CARD, stroke=LINE, r=12, sw=1.3))
    b.append(f'<rect x="{M}" y="262" width="6" height="68" rx="3" fill="{ACCENT}"/>')
    b.append(txt(M + 22, 292, "2. ruleEvaluate：确定性规则", 19, ACCENT, "600"))
    b.append(txt(M + 22, 316, "金额、支付天数、是否发货、是否有凭证", 15.5, SUB))

    b.append(arrow(W / 2, 332, W / 2, 360, color=ACCENT2, sw=1.8, head=7))
    b.append(txt(W / 2 + 12, 351, "按规则分支", 15.5, SUB))

    card(b, 364, 78, "≤ 200 元且未发货 → autoApprove", [
        "自动通过，流程结束（不调用模型、不经过人工）",
    ], GREEN, line_size=15)
    card(b, 454, 78, "超过 7 天 / 已发货无凭证 → reject", [
        "规则拒绝，流程结束（同样不调用模型）",
    ], RED, line_size=15)
    card(b, 544, 92, "其他 → aiReview → humanApproval", [
        "AI 只做风险摘要；审批节点暂停并写断点",
        "批准 → refund；拒绝 → reject",
    ], AMBER, line_size=15, line_gap=21)

    b.append(rect(M, 654, W - 2 * M, 74, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 681, "审批节点合理重跑是幂等的：先检查是否已有 approved 输入，", 15.5, AMBER))
    b.append(txt(M + 16, 705, "没有就暂停；恢复时复用同一状态与断点。", 15.5, AMBER))
    return svg(W, H, b)


# ── 图 3：断点与恢复 ───────────────────────────────────────
def fig3():
    H = 750
    b, _ = header("断点：随时可停，按 runId 续跑", [
        "每次节点后写 checkpoint；",
        "人工审批只是其中一种暂停。",
    ])
    y = 160
    cards = [
        (BLUE, 96, "RUNNING（每节点后）", [
            "断点：node=下一个待执行节点 + state + steps",
            "进程崩溃 → resume(runId) 从该节点继续",
        ]),
        (AMBER, 96, "WAITING_INPUT（人工审批暂停）", [
            "node=当前审批节点，返回 prompt",
            "外部提交输入后才回来恢复",
        ]),
        (ACCENT, 112, "resume(runId, input) 合并输入", [
            "WAITING：重跑暂停节点（写入审批结果）",
            "RUNNING：从下一个节点继续，不重跑已完成节点",
            "已结束的 COMPLETED / FAILED 拒绝恢复",
        ]),
        (GREEN, 96, "COMPLETED / FAILED", [
            "COMPLETED 写最终 state；FAILED 写 error + node",
            "最大步数超限也会进入 FAILED",
        ]),
    ]
    arrows = ["", "resume", "", ""]
    for i, (color, h, title, lines) in enumerate(cards):
        b.append(rect(M, y, W - 2 * M, h, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="{h}" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 32, title, 19, color, "600"))
        ly = y + 58
        for line in lines:
            b.append(txt(M + 22, ly, line, 15.5, SUB))
            ly += 22
        if i < len(cards) - 1:
            ny = y + h
            b.append(arrow(W / 2, ny, W / 2, ny + 22, color=ACCENT2, sw=1.8, head=7))
            if arrows[i + 1]:
                b.append(txt(W / 2 + 12, ny + 15, arrows[i + 1], 15, SUB))
            y = ny + 30
    b.append(rect(M, 666, W - 2 * M, 62, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 692, "本示例：JSON 文件断点（原子替换 + Base64 安全文件名）", 15, AMBER))
    b.append(txt(M + 16, 716, "生产：共享数据库 + 幂等/并发控制，防重复 resume", 15, AMBER))
    return svg(W, H, b)


def main():
    FIG_DIR.mkdir(parents=True, exist_ok=True)
    if TMP_DIR.exists():
        shutil.rmtree(TMP_DIR)
    TMP_DIR.mkdir(parents=True)
    figs = {
        "fig1-workflow-vs-agent.svg": fig1(),
        "fig2-refund-workflow.svg": fig2(),
        "fig3-checkpoint-resume.svg": fig3(),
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
