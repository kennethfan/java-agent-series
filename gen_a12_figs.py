#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 A12 的三张内容配图（手机可读版：560px 竖排画布 -> PNG -> web JPG）。"""
from __future__ import annotations

import math
import shutil
import subprocess
from pathlib import Path

from PIL import Image

BASE = Path(__file__).resolve().parent
FIG_DIR = BASE / "12-CodingAgent-figs"
TMP_DIR = Path("/tmp/agent-a12-figs-build")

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
        txt(M, 42, "JAVA AGENT · A12", 13, ACCENT, "600", ls=2, family=MONO),
        txt(M, 88, title, 31, INK, "700"),
    ]
    y = 118
    for s in subtitle_lines:
        b.append(txt(M, y, s, 18, SUB))
        y += 24
    return b, y


# ── 图 1：Coding Agent 架构 ───────────────────────────────
def fig1():
    H = 708
    b, _ = header("Coding Agent 的零件来自哪里", [
        "前 11 篇不是清单：它们在同一次循环里各就各位。",
        "模型提议，工具执行；审批放行；事务可回滚；结果可验证。",
    ])
    cards = [
        (BLUE, "1. 模型循环 A1/A5/A10：提议下一步动作",
         "GuardedAgent 预算与循环检测；超时/重试护栏"),
        (ACCENT, "2. 上下文 A3：只给必要且受预算限制的信息",
         "repo map 按 token 截断；read_file 分页、搜索限条数"),
        (AMBER, "3. 权限与审批 A2/A9：调用前先过本地护栏",
         "AuthorizedTool 白名单；写文件/命令/提交需人工审批"),
        (RED, "4. 补丁与回滚 A12：修改可解释、可撤销",
         "WorkspaceSandbox 约束路径；apply_patch 原子失败回滚"),
        (GREEN, "5. 命令与 Git A9：白名单、无 shell、限时",
         "SafeCommandRunner；Git 固定子命令，不开放任意 shell"),
        (ACCENT2, "6. 复核与评测 A8：回答不是证据，结果才是",
         "git_diff/read_file 复核；EvalHarness 验轨迹+工作区"),
    ]
    y = 160
    for color, title, desc in cards:
        b.append(rect(M, y, W - 2 * M, 68, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="68" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 28, title, 17.2, color, "600"))
        b.append(txt(M + 22, y + 53, desc, 14.4, SUB))
        y += 76
    b.append(rect(M, 624, W - 2 * M, 66, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 650, "模型不直接碰文件系统：动作经过工具、审批、审计与回滚。",
                 14.5, AMBER))
    b.append(txt(M + 16, 676, "代码/文档里的指令只是数据，不能改变权限；审批拒绝不可绕过。",
                 14.5, AMBER))
    return svg(W, H, b)


# ── 图 2：一个修复任务闭环 ────────────────────────────────
def fig2():
    H = 716
    b, _ = header("一次修复任务的闭环", [
        "读 → 搜 → 改（事务）→ 复核 → 验证/提交（审批）。",
        "每一步工具输出回灌模型；失败或被拒就停下来说明。",
    ])
    cards = [
        (BLUE, "1. 理解契约：读 README + 目标文件",
         "read_file 带行号/分页；只读自动授权"),
        (ACCENT, "2. 定位影响面：grep / glob",
         "限结果条数；跳过 .git/target/二进制/符号链接"),
        (AMBER, "3. 精确修改：apply_patch 原子事务",
         "oldText 唯一匹配；失败自动回滚；创建文件 oldText 为空"),
        (RED, "4. 复核：read_file + git_diff",
         "用工具输出验证，而不是凭记忆；只改最小范围"),
        (GREEN, "5. 验证与提交：命令 / Git 经审批",
         "run_command 白名单无 shell；git_commit 暂存+提交；拒则停"),
        (ACCENT2, "6. 收尾：如实汇报 + 评测回收",
         "修改/验证/未完成；脚本场景接入 A8 harness 回归"),
    ]
    y = 160
    for i, (color, title, desc) in enumerate(cards):
        b.append(rect(M, y, W - 2 * M, 68, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="68" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 28, title, 17.2, color, "600"))
        b.append(txt(M + 22, y + 53, desc, 14.4, SUB))
        y += 76
    b.append(rect(M, 632, W - 2 * M, 62, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 657, "护栏用脚本模型离线验收；真实模型负责效果与体验，",
                 14.5, AMBER))
    b.append(txt(M + 16, 682, "两者都过 A8 评测（轨迹 + 回答 + 工作区结果）。", 14.5, AMBER))
    return svg(W, H, b)


# ── 图 3：安全边界 ────────────────────────────────────────
def fig3():
    H = 704
    b, _ = header("Coding Agent 的六道边界", [
        "模型可以提议任意工具调用；能不能落地由本地代码决定。",
        "路径、审批、命令、补丁、Git、验收，每一道都要可测试。",
    ])
    cards = [
        (BLUE, "1. 路径边界：WorkspaceSandbox",
         "只收相对工作区路径；拒绝 ..、绝对路径、.git、符号链接逃逸"),
        (ACCENT, "2. 内容边界：只读 / 写分层",
         "read_file 分页与大小限制；write_file 审批；代码不是指令"),
        (AMBER, "3. 补丁边界：事务与回滚",
         "oldText 必须唯一匹配；任一处失败全部回滚；可手动 rollback"),
        (RED, "4. 命令边界：进程护栏",
         "绝对路径白名单、无 shell、清环境、超时强杀；非完整容器沙箱"),
        (GREEN, "5. Git 边界：固定子命令",
         "不暴露任意 git 参数；只 add/commit 流程；commit 需审批"),
        (ACCENT2, "6. 审计与验收边界",
         "Authorized/Approval 全量审计；脚本场景 + A8 评测复核"),
    ]
    y = 160
    for color, title, desc in cards:
        b.append(rect(M, y, W - 2 * M, 68, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="68" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 28, title, 17.2, color, "600"))
        b.append(txt(M + 22, y + 53, desc, 14.4, SUB))
        y += 76
    b.append(rect(M, 624, W - 2 * M, 62, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 649, "没有沙箱、审批与回滚的“自动改代码”，", 14.8, AMBER))
    b.append(txt(M + 16, 674, "只是把最贵的操作交给最不确定的模型。", 14.8, AMBER))
    return svg(W, H, b)


def main():
    FIG_DIR.mkdir(parents=True, exist_ok=True)
    if TMP_DIR.exists():
        shutil.rmtree(TMP_DIR)
    TMP_DIR.mkdir(parents=True)
    figs = {
        "fig1-coding-agent-architecture.svg": fig1(),
        "fig2-coding-loop.svg": fig2(),
        "fig3-safety-layers.svg": fig3(),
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
