#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 A8 的三张内容配图（手机可读版：560px 竖排画布 -> PNG -> web JPG）。"""
from __future__ import annotations

import math
import shutil
import subprocess
from pathlib import Path

from PIL import Image

BASE = Path(__file__).resolve().parent
FIG_DIR = BASE / "08-评测-figs"
TMP_DIR = Path("/tmp/agent-a8-figs-build")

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
        txt(M, 42, "JAVA AGENT · A8", 13, ACCENT, "600", ls=2, family=MONO),
        txt(M, 88, title, 32, INK, "700"),
    ]
    y = 118
    for s in subtitle_lines:
        b.append(txt(M, y, s, 18, SUB))
        y += 24
    return b, y


# ── 图 1：评测闭环 ─────────────────────────────────────────
def fig1():
    H = 660
    b, _ = header("评测闭环：从用例到门禁", [
        "每个用例独立执行并记录轨迹；",
        "规则检查便宜确定，语义裁判补充，报告汇总成指标。",
    ])
    cards = [
        (BLUE, "1. EvalCase + EvalTarget", "用例输入/期望/参考答案 → 执行一次（可插桩）"),
        (GREEN, "2. RuleEvaluator：轨迹与关键词", "工具序列匹配、必需词、禁用词；定位到具体规则"),
        (ACCENT, "3. LlmAnswerJudge：语义裁判（可选）", "严格 JSON、score 0..1；坏输出/异常 fail-closed"),
        (AMBER, "4. EvalResult：判定 + 延迟 + Span 指标", "模型/工具调用次数、token、错误、成本估算"),
        (GREEN, "5. EvalReport：汇总 + CI 门禁", "通过率/平均延迟/失败用例；对比 EVAL_MIN_PASS_RATE"),
    ]
    y = 160
    for i, (color, title, desc) in enumerate(cards):
        b.append(rect(M, y, W - 2 * M, 70, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="70" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 29, title, 18.5, color, "600"))
        b.append(txt(M + 22, y + 54, desc, 15.5, SUB))
        if i < len(cards) - 1:
            b.append(arrow(W / 2, y + 72, W / 2, y + 88, color=ACCENT2, sw=1.7, head=7))
        y += 80
    # y 完成后 = 560
    b.append(rect(M, 574, W - 2 * M, 62, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 599, "JUnit 5：@TestFactory 为每个用例生成 DynamicTest", 15.5, AMBER))
    b.append(txt(M + 16, 622, "失败能定位到 caseId + 规则名 + 裁判理由", 15.5, AMBER))
    return svg(W, H, b)


# ── 图 2：一次执行的 Span ──────────────────────────────────
def fig2():
    H = 700
    b, _ = header("一次执行，留下哪些 Span", [
        "每个模型/工具调用都是一个 Span；",
        "属性键对齐 OpenTelemetry GenAI 语义约定。",
    ])
    b.append(rect(M, 160, W - 2 * M, 308, fill=CARD, stroke=LINE, r=12, sw=1.3))

    rows = [
        (168, BLUE, "CHAT   chat deepseek-chat   OK", [
            "gen_ai.operation.name=chat",
            "gen_ai.request.model=deepseek-chat",
            "gen_ai.usage.input_tokens=120 · output_tokens=35",
        ]),
        (266, GREEN, "TOOL   execute_tool lookup_order   OK", [
            "gen_ai.operation.name=execute_tool",
            "gen_ai.tool.name=lookup_order",
        ]),
        (350, BLUE, "CHAT   chat deepseek-chat   OK", [
            "gen_ai.operation.name=chat",
            "gen_ai.request.model=deepseek-chat",
            "gen_ai.usage.input_tokens=150 · output_tokens=40",
        ]),
    ]
    for top, color, title, details in rows:
        b.append(txt(M + 20, top + 24, title, 16, color, "600", family=MONO))
        ly = top + 46
        for line in details:
            b.append(txt(M + 20, ly, line, 13.5, SUB, family=MONO))
            ly += 18
    for divider in (256, 338):
        b.append(f'<line x1="{M + 20}" y1="{divider}" x2="{W - M - 20}" y2="{divider}" '
                 f'stroke="{LINE}" stroke-width="1"/>')

    b.append(rect(M, 486, W - 2 * M, 112, fill=CARD, stroke=LINE, r=12, sw=1.3))
    b.append(txt(M + 20, 514, "TraceMetrics 汇总", 18.5, ACCENT, "600"))
    b.append(txt(M + 20, 540, "模型 2 · 工具 1 · 错误 0 · Span 3 · 耗时按 Span 汇总",
                 14.5, INK))
    b.append(txt(M + 20, 564, "tokens 输入 270 / 输出 75（合计 345）", 14.5, INK))
    b.append(txt(M + 20, 588, "成本 = tokens × 配置单价；usage 缺失时估算并标记 estimated",
                 14, SUB))

    b.append(rect(M, 614, W - 2 * M, 60, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 638, "不要把估算当账单；单价从配置读取，不写死。", 15, AMBER))
    b.append(txt(M + 16, 661, "注意 semconv 版本迁移：如 gen_ai.provider.name / gen_ai.system",
                 14.5, AMBER))
    return svg(W, H, b)


# ── 图 3：报告与裁判门禁 ───────────────────────────────────
def fig3():
    H = 710
    b, _ = header("报告怎么读：先看失败，再看通过率", [
        "规则失败给出定位；裁判只补充语义；",
        "通过率必须和样本、延迟、token、成本一起看。",
    ])
    b.append(rect(M, 160, W - 2 * M, 196, fill=CARD, stroke=LINE, r=12, sw=1.3))
    b.append(txt(M + 20, 188, "EvalReport（示意图）", 18.5, ACCENT, "600"))
    b.append(txt(M + 20, 218, "2/3 通过 · 通过率 66.7% · 平均延迟 1820 ms", 18, INK, "600"))
    rows = [
        (GREEN, 248, "PASS  policy-query · 规则 3/3 · 裁判 0.90"),
        (RED, 278, "FAIL  refund-shipped · keyword.required:退货 · 裁判 0.40"),
        (GREEN, 308, "PASS  refund-low-unshipped · 规则 3/3 · 裁判 0.80"),
    ]
    for color, y, line in rows:
        b.append(txt(M + 20, y, line, 15, color, "600"))
    b.append(txt(M + 20, 338, "失败详情保留：caseId / 规则名 / 期望与实际 / 裁判理由", 14, SUB))

    gates = [
        (RED, "规则失败：核对期望/实际工具轨迹与关键词"),
        (AMBER, "裁判失败：读 reasoning；独立模型 + 固定 rubric"),
        (ACCENT, "裁判坏输出：fail-closed（passed=false, score=0）"),
        (GREEN, "CI 门禁：通过率 < EVAL_MIN_PASS_RATE → 退出 1"),
    ]
    y = 372
    for color, text in gates:
        b.append(rect(M, y, W - 2 * M, 52, fill=CARD, stroke=LINE, r=10, sw=1.2))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="52" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 32, text, 16.5, color, "600"))
        y += 60

    b.append(rect(M, 622, W - 2 * M, 64, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 648, "样本少时通过率波动大：报告必须带用例数与失败明细。", 15, AMBER))
    b.append(txt(M + 16, 672, "LLM 裁判不是真值：用人工标注校准，定期抽检。", 15, AMBER))
    return svg(W, H, b)


def main():
    FIG_DIR.mkdir(parents=True, exist_ok=True)
    if TMP_DIR.exists():
        shutil.rmtree(TMP_DIR)
    TMP_DIR.mkdir(parents=True)
    figs = {
        "fig1-eval-harness.svg": fig1(),
        "fig2-observability-spans.svg": fig2(),
        "fig3-report-gates.svg": fig3(),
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
