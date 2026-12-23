#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 A10 的三张内容配图（手机可读版：560px 竖排画布 -> PNG -> web JPG）。"""
from __future__ import annotations

import math
import shutil
import subprocess
from pathlib import Path

from PIL import Image

BASE = Path(__file__).resolve().parent
FIG_DIR = BASE / "10-稳定性-figs"
TMP_DIR = Path("/tmp/agent-a10-figs-build")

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
        txt(M, 42, "JAVA AGENT · A10", 13, ACCENT, "600", ls=2, family=MONO),
        txt(M, 88, title, 32, INK, "700"),
    ]
    y = 118
    for s in subtitle_lines:
        b.append(txt(M, y, s, 18, SUB))
        y += 24
    return b, y


# ── 图 1：可靠性链 ────────────────────────────────────────
def fig1():
    H = 708
    b, _ = header("一次模型调用的可靠性链", [
        "分层装饰，各管一件事；调用顺序决定语义。",
        "只重试幂等调用；流式已输出增量后不要整体重试。",
    ])
    cards = [
        (BLUE, "1. ModelRouter 路由：按任务/成本选模型",
         "按任务、成本、预算选路；规则需评测验证"),
        (BLUE, "2. Throttled 限流：令牌桶 + 并发许可",
         "并发已满 / 无令牌 → RATE_LIMITED；许可 finally 释放"),
        (GREEN, "3. Caching 缓存：同键命中直接返回",
         "键含 messages + tools；按模型/租户/版本隔离，带 TTL"),
        (AMBER, "4. CircuitBreaker 熔断：失败打开，半开探测",
         "连续失败 → OPEN；等待后半开只放一个探测"),
        (RED, "5. Retrying 重试：仅瞬时错误，指数退避",
         "只重试 TIMEOUT/NETWORK/429/5xx；有上限与中断处理"),
        (ACCENT2, "6. TimeLimited 超时：Future.get 超时取消",
         "独立线程 + 超时 TIMEOUT；不能保证远端已停止计费"),
    ]
    y = 160
    for color, title, desc in cards:
        b.append(rect(M, y, W - 2 * M, 68, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="68" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 28, title, 17.5, color, "600"))
        b.append(txt(M + 22, y + 53, desc, 14.5, SUB))
        y += 76
    b.append(rect(M, 624, W - 2 * M, 66, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 650, "主模型不可用 → Fallback 降级；调用成功 → CostTracker 记账。",
                 14.5, AMBER))
    b.append(txt(M + 16, 676, "超时取消只是本地中断：远端可能仍在生成并计费。",
                 14.5, AMBER))
    return svg(W, H, b)


# ── 图 2：失败分类 ────────────────────────────────────────
def fig2():
    H = 704
    b, _ = header("失败分类：重试、熔断还是快失败", [
        "别把所有异常都重试；分类错误会把 401 放大成风暴。",
        "ModelCallException：kind + statusCode + retryable",
    ])
    b.append(rect(M, 158, W - 2 * M, 46, fill=ACCENT_LIGHT, stroke=LINE, r=10, sw=1.2))
    b.append(txt(W / 2, 187, "模型调用失败：先分类，再决定动作",
                 17, ACCENT, "600", anchor="middle"))
    cards = [
        (BLUE, "TIMEOUT / NETWORK → 可重试",
         "指数退避 + 次数上限；超时取消不保证远端停止计费"),
        (AMBER, "429 RATE_LIMITED / 5xx → 可重试",
         "退避；连续失败触发熔断，必要时降级到备用模型"),
        (RED, "401/403 · 4xx → 不重试",
         "鉴权/参数错误：快速失败，修正配置而不是重试"),
        (ACCENT, "INVALID_RESPONSE → 不重试",
         "解析/协议错误：检查模型版本、响应格式与网关"),
        (GREEN, "CIRCUIT_OPEN → 不重试",
         "熔断打开：走 Fallback 或返回“稍后再试”，保护下游"),
    ]
    y = 218
    for color, title, desc in cards:
        b.append(rect(M, y, W - 2 * M, 72, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="72" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 28, title, 17, color, "600"))
        b.append(txt(M + 22, y + 53, desc, 14.5, SUB))
        y += 80
    b.append(rect(M, 628, W - 2 * M, 54, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 652, "Fallback 默认只接可重试错误与 CIRCUIT_OPEN；", 14.5, AMBER))
    b.append(txt(M + 16, 674, "鉴权/参数/解析错误不降级，避免掩盖配置问题。", 14.5, AMBER))
    return svg(W, H, b)


# ── 图 3：流式与成本 ──────────────────────────────────────
def fig3():
    H = 752
    b, _ = header("流式、路由与成本账本", [
        "流式看增量与结束；路由决定用哪个模型；",
        "成本账本只按响应里的真实 usage 计费。",
    ])
    b.append(rect(M, 158, W - 2 * M, 178, fill=CARD, stroke=LINE, r=12, sw=1.3))
    b.append(txt(M + 20, 187, "SSE 流式：按事件消费，增量拼接", 18.5, BLUE, "600"))
    b.append(txt(M + 20, 212, 'data: {"choices":[{"delta":{"content":"流"}}]}',
                 13, SUB, family=MONO))
    b.append(txt(M + 20, 232, 'data: {"choices":[{"delta":{"content":"式"}}]}',
                 13, SUB, family=MONO))
    b.append(txt(M + 20, 261, "→ onDelta 收到“流”“式”；tool_calls 分片按 index 聚合",
                 14.5, INK))
    b.append(txt(M + 20, 285, "→ finish_reason=stop / [DONE] 收尾；错误映射异常",
                 14.5, INK))
    b.append(txt(M + 20, 313, "流式一旦已输出增量，不要整体重试。", 14.5, AMBER))

    b.append(rect(M, 348, W - 2 * M, 108, fill=CARD, stroke=LINE, r=12, sw=1.3))
    b.append(txt(M + 20, 377, "模型路由：按任务/成本选，规则要评测", 18.5, ACCENT, "600"))
    b.append(txt(M + 20, 404, "示例 byUserInputLength(20)：短问题→cheap；长问题→strong",
                 14.5, INK))
    b.append(txt(M + 20, 430, "生产用任务分类/预算/健康度；未知路由快速失败",
                 14.5, SUB))

    b.append(rect(M, 468, W - 2 * M, 166, fill=CARD, stroke=LINE, r=12, sw=1.3))
    b.append(txt(M + 20, 497, "成本账本：真实 usage，不把估算混进账单", 18.5, GREEN, "600"))
    b.append(txt(M + 20, 522, "成本 = 输入 token × 输入单价 + 输出 token × 输出单价",
                 14, INK))
    b.append(txt(M + 20, 545, "（USD / 百万 token，BigDecimal 保留 8 位小数）",
                 14, SUB))
    b.append(txt(M + 20, 572, "示例：2 次请求，token 2300/800，总成本 $0.00823600",
                 14, INK))
    b.append(txt(M + 20, 598, "usage 缺失 → unbilledRequests +1；单价来自配置",
                 14, SUB))

    b.append(rect(M, 646, W - 2 * M, 64, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 672, "限流/缓存/成本要按租户、模型、版本隔离；", 14.5, AMBER))
    b.append(txt(M + 16, 696, "生产用 A8 指标看 P95/P99，而不是只看平均值。", 14.5, AMBER))
    return svg(W, H, b)


def main():
    FIG_DIR.mkdir(parents=True, exist_ok=True)
    if TMP_DIR.exists():
        shutil.rmtree(TMP_DIR)
    TMP_DIR.mkdir(parents=True)
    figs = {
        "fig1-reliability-chain.svg": fig1(),
        "fig2-failure-classification.svg": fig2(),
        "fig3-stream-routing-cost.svg": fig3(),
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
