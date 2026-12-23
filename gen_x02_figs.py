#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 X2 的三张内容配图（手机可读版：560px 竖排画布 -> PNG -> web JPG）。"""
from __future__ import annotations

import shutil
import subprocess
from pathlib import Path

from PIL import Image

BASE = Path(__file__).resolve().parent
FIG_DIR = BASE / "X2-JDK21-figs"
TMP_DIR = Path("/tmp/agent-x02-figs-build")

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
        txt(M, 42, "JAVA AGENT · X2", 13, ACCENT, "600", ls=2, family=MONO),
        txt(M, 88, title, 31, INK, "700"),
    ]
    y = 118
    for line in subtitles:
        b.append(txt(24, y, line, 18, SUB))
        y += 24
    return b


# ── 图 1：三种并发模型，三种代价 ─────────────────────────────
def fig1():
    H = 692
    b = header("三种并发模型，三种代价", [
        "平台线程池 / 虚拟线程 / 结构化并发，不是替代关系。",
        "按任务性质选模型，并把限流、取消与清理做对。",
    ])
    cards = [
        (BLUE, "1. 平台线程池（A2/A10 现状）",
         ["线程创建与栈开销大，池大小近似并发上限",
          "阻塞占住平台线程；适合 CPU 密集与少量长任务"]),
        (ACCENT, "2. 虚拟线程（JDK 21 正式）",
         ["一任务一线程；阻塞 I/O 时让出载体线程",
          "提高等待型任务吞吐；不提高 CPU 算力"]),
        (GREEN, "3. 结构化并发（JDK 21 preview）",
         ["父作用域拥有子任务：join、取消与异常传播",
          "失败或超时取消兄弟；子任务不逃出作用域"]),
        (AMBER, "4. 选择与组合",
         ["I/O 工具/子 Agent 扇出：虚拟线程 + 信号量限流",
          "CPU 密集用平台固定池；写操作与危险动作仍串行"]),
    ]
    y = 160
    for color, title, lines in cards:
        b.append(rect(M, y, W - 2 * M, 94, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="94" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 28, title, 17.2, color, "600"))
        b.append(txt(M + 22, y + 53, lines[0], 14.0, SUB))
        b.append(txt(M + 22, y + 74, lines[1], 14.0, SUB))
        y += 104
    b.append(rect(M, 590, W - 2 * M, 64, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 615, "虚拟线程不是线程池，也不是限流器；结构化并发是控制流，不是权限。",
                 14.2, AMBER))
    b.append(txt(M + 16, 640, "JDK 21 preview 需开启 enable-preview，升级 JDK 前要核对并迁移。",
                 14.2, AMBER))
    return svg(H, b)


# ── 图 2：工具批次的虚拟线程执行器 ───────────────────────────
def fig2():
    H = 716
    b = header("工具批次的虚拟线程执行器", [
        "只读+幂等才并发；混入写/非幂等则整批串行。",
        "信号量限流、整批超时取消、结果按输入顺序返回。",
    ])
    cards = [
        (BLUE, "1. 批次分类",
         "全为只读+幂等且多于 1 个 → 并行；否则整批串行"),
        (ACCENT, "2. 一调用一虚拟线程",
         "newVirtualThreadPerTaskExecutor；Semaphore 限制在途数"),
        (AMBER, "3. 下游阻塞",
         "sleep/HTTP/DB 阻塞让出载体；CPU 密集任务别塞进来"),
        (RED, "4. 超时与取消",
         "deadline 到 → cancel(true) 中断；结果标记 ERROR 超时"),
        (GREEN, "5. 结果保序",
         "Future 按输入顺序汇总；tool_call_id 必须对齐"),
        (ACCENT2, "6. 关闭与陷阱",
         "close() 等待任务结束；JDK 21 中 synchronized 阻塞会 pin 载体"),
    ]
    y = 160
    for color, title, desc in cards:
        b.append(rect(M, y, W - 2 * M, 68, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="68" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 28, title, 17.0, color, "600"))
        b.append(txt(M + 22, y + 53, desc, 13.8, SUB))
        y += 76
    b.append(rect(M, 628, W - 2 * M, 68, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 653, "虚拟线程让阻塞变便宜，但下游连接、权限与写操作不能放开。",
                 14.1, AMBER))
    b.append(txt(M + 16, 678, "不可中断的阻塞会让取消和 close 失效；超时要配可中断阻塞点。",
                 14.1, AMBER))
    return svg(H, b)


# ── 图 3：结构化扇出 ───────────────────────────────────────
def fig3():
    H = 684
    b = header("结构化扇出：成功、失败与竞速", [
        "ShutdownOnFailure：全部成功才返回；任一失败立即取消兄弟。",
        "ShutdownOnSuccess：竞速取第一个成功；超时/关闭等待清理。",
    ])
    cards = [
        (BLUE, "1. ShutdownOnFailure：全有或全无",
         ["fork 多路工具 → joinUntil(deadline) → throwIfFailed",
          "任一失败/超时立即取消其余；工具 ERROR 文本视为失败"]),
        (GREEN, "2. ShutdownOnSuccess：多来源竞速",
         ["第一个成功即返回，取消更慢的来源",
          "全部失败才抛异常；超时同样触发取消"]),
        (AMBER, "3. 作用域规则：不要 fire-and-forget",
         ["fork 只存在于作用域内；父线程 join 后才能离开",
          "try-with-resources 的 close 取消剩余并等待清理"]),
        (RED, "4. 取消是协作式的",
         ["sleep/await/可中断锁会响应中断；忽略中断会拖住 close",
          "超时用 joinUntil；不要在子任务间共享可变状态"]),
    ]
    y = 160
    for color, title, lines in cards:
        b.append(rect(M, y, W - 2 * M, 88, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="88" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 27, title, 17.0, color, "600"))
        b.append(txt(M + 22, y + 51, lines[0], 13.8, SUB))
        b.append(txt(M + 22, y + 72, lines[1], 13.8, SUB))
        y += 96
    b.append(rect(M, 552, W - 2 * M, 68, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 577, "JDK 21 中 StructuredTaskScope 仍是 preview：编译与运行",
                 14.2, AMBER))
    b.append(txt(M + 16, 602, "都要 enable-preview；不要在作用域外泄漏子任务或线程。",
                 14.2, AMBER))
    return svg(H, b)


def main():
    FIG_DIR.mkdir(parents=True, exist_ok=True)
    if TMP_DIR.exists():
        shutil.rmtree(TMP_DIR)
    TMP_DIR.mkdir(parents=True)
    figs = {
        "fig1-thread-models.svg": fig1(),
        "fig2-vthread-tool-runner.svg": fig2(),
        "fig3-structured-fanout.svg": fig3(),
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
