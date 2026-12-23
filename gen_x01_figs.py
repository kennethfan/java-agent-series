#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 X1 的三张内容配图（手机可读版：560px 竖排画布 -> PNG -> web JPG）。"""
from __future__ import annotations

import shutil
import subprocess
from pathlib import Path

from PIL import Image

BASE = Path(__file__).resolve().parent
FIG_DIR = BASE / "X1-MCPServer-figs"
TMP_DIR = Path("/tmp/agent-x01-figs-build")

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
        txt(M, 42, "JAVA AGENT · X1", 13, ACCENT, "600", ls=2, family=MONO),
        txt(M, 88, title, 31, INK, "700"),
    ]
    y = 118
    for line in subtitles:
        b.append(txt(24, y, line, 18, SUB))
        y += 24
    return b


# ── 图 1：同一套工具，两种传输 ──────────────────────────────
def fig1():
    H = 692
    b = header("同一套工具，两种传输", [
        "stdio 是本地子进程管道；Streamable HTTP 是网络端点 /mcp。",
        "业务 handler 与 schema 不变，运行方式与安全边界不同。",
    ])
    cards = [
        (BLUE, "stdio：标准输入输出管道",
         ["stdin 读换行 JSON-RPC → 处理 → stdout 写响应；stderr 只放日志",
          "客户端作为父进程拉起；生命周期受客户端管理；stdout 必须洁净"]),
        (ACCENT, "Streamable HTTP：Servlet 端点",
         ["POST /mcp 发送 JSON-RPC；响应 JSON 或 SSE 流；会话 ID 维持状态",
          "可由多个客户端连接；需 Host/Origin 校验、认证与 TLS"]),
        (GREEN, "共用服务端层：McpServer + ToolSpecification",
         ["initialize / tools/list / tools/call 与 handler 校验同一套",
          "换传输只需替换 TransportProvider，不改业务逻辑与 Schema"]),
        (AMBER, "安全边界：两种传输不一样",
         ["stdio 继承启动用户的权限；HTTP 是新的网络入口",
          "示例只绑回环；生产加认证、限流、审计与依赖/容器隔离"]),
    ]
    y = 160
    for color, title, lines in cards:
        b.append(rect(M, y, W - 2 * M, 94, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="94" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 28, title, 17.2, color, "600"))
        b.append(txt(M + 22, y + 53, lines[0], 14.2, SUB))
        b.append(txt(M + 22, y + 74, lines[1], 14.2, SUB))
        y += 104
    b.append(rect(M, 590, W - 2 * M, 64, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 615, "别自己重写 JSON-RPC 细节：用 SDK，并用真实客户端测试。",
                 14.6, AMBER))
    b.append(txt(M + 16, 640, "stdio 污染、握手与会话问题，只测 handler 是发现不了的。",
                 14.6, AMBER))
    return svg(H, b)


# ── 图 2：一次 MCP 工具调用的旅程 ───────────────────────────
def fig2():
    H = 716
    b = header("一次 MCP 工具调用的旅程", [
        "MCP 调用三步：initialize、tools/list、tools/call。",
        "Schema 描述，handler 校验；错误分协议与工具两层。",
    ])
    cards = [
        (BLUE, "1. initialize：握手与能力协商",
         "客户端发版本/能力/身份；服务端回版本、tools 与 serverInfo"),
        (ACCENT, "2. tools/list：工具目录",
         "返回 name、description、inputSchema 与 annotations"),
        (AMBER, "3. 模型/客户端选择工具",
         "按描述与 Schema 生成调用；annotations 只是提示，不是权限"),
        (RED, "4. tools/call：执行与校验",
         "arguments → SDK 解析 → handler 校验（拒绝额外字段与非法值）"),
        (GREEN, "5. 结果与错误分层",
         "业务失败 → isError=true；协议问题 → JSON-RPC error"),
        (ACCENT2, "6. 响应回客户端",
         "文本结果回到 Agent；状态留在服务端（本示例仅内存）"),
    ]
    y = 160
    for color, title, desc in cards:
        b.append(rect(M, y, W - 2 * M, 68, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="68" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 28, title, 17.0, color, "600"))
        b.append(txt(M + 22, y + 53, desc, 14.0, SUB))
        y += 76
    b.append(rect(M, 628, W - 2 * M, 64, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 653, "stdio 模式下 stdout 只能出现协议消息；启动日志、",
                 14.6, AMBER))
    b.append(txt(M + 16, 678, "Maven 输出与日志实现都必须重定向到 stderr。", 14.6, AMBER))
    return svg(H, b)


# ── 图 3：MCP 服务端上线前的边界清单 ─────────────────────────
def fig3():
    H = 716
    b = header("MCP 服务端上线前的边界清单", [
        "stdio 继承本机权限；HTTP 是新的网络入口。",
        "协议连通只是开始：认证、审批、审计与隔离不能省。",
    ])
    cards = [
        (BLUE, "1. 传输边界：stdio / HTTP",
         "stdio 靠父进程管理；HTTP 只绑回环并校验 Host/Origin"),
        (ACCENT, "2. 认证与授权",
         "示例无认证；生产加 OAuth/Bearer、最小角色与按工具授权"),
        (AMBER, "3. 工具面最小化",
         "只暴露必要能力；读写与危险分级；不开放任意 shell 或文件系统"),
        (RED, "4. 校验、限流与错误信息",
         "Schema + handler 双校验；错误不泄露堆栈/密钥；限制大小与速率"),
        (GREEN, "5. 副作用、幂等与审计",
         "写工具需幂等键、审批与审计；示例不持久化，生产要记调用者"),
        (ACCENT2, "6. 依赖与验收",
         "锁定 SDK 与依赖树；用真实 stdio/HTTP 客户端与 conformance 验收"),
    ]
    y = 160
    for color, title, desc in cards:
        b.append(rect(M, y, W - 2 * M, 68, fill=CARD, stroke=LINE, r=12, sw=1.3))
        b.append(f'<rect x="{M}" y="{y}" width="6" height="68" rx="3" fill="{color}"/>')
        b.append(txt(M + 22, y + 28, title, 17.0, color, "600"))
        b.append(txt(M + 22, y + 53, desc, 13.9, SUB))
        y += 76
    b.append(rect(M, 628, W - 2 * M, 64, fill="#FFF8EE", stroke="#E8C9A0", r=10, sw=1.2))
    b.append(txt(M + 16, 653, "没有认证、限流与权限分级的 MCP 服务，",
                 14.6, AMBER))
    b.append(txt(M + 16, 678, "只是把本地能力挂到了网上。", 14.6, AMBER))
    return svg(H, b)


def main():
    FIG_DIR.mkdir(parents=True, exist_ok=True)
    if TMP_DIR.exists():
        shutil.rmtree(TMP_DIR)
    TMP_DIR.mkdir(parents=True)
    figs = {
        "fig1-two-transports.svg": fig1(),
        "fig2-request-lifecycle.svg": fig2(),
        "fig3-server-security.svg": fig3(),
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
