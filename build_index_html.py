#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""生成 Java Agent 开发实战系列索引页 index.html（单文件、无外部依赖、可离线打开）。

只读取本目录文章文件名与模块名做链接检查，不修改任何文章。
"""
from __future__ import annotations

from pathlib import Path

BASE = Path(__file__).resolve().parent
OUT = BASE / "index.html"
REPO = "https://github.com/kennethfan/java-agent-demos"

ARTICLES = [
    {
        "id": "a01", "badge": "A01", "cat": "core", "cat_label": "核心篇", "stage": "地基",
        "title": "一个 Agent 的本质：模型 + 工具 + 循环",
        "desc": "从一次 Chat Completions 出发，亲手写出消息回填、工具调用与能终止的最小 Agent 循环。",
        "tags": ["Agent 循环", "工具调用", "OpenAI 兼容协议"],
        "file": "01-Agent的本质.html", "md": "01-Agent的本质.md", "module": "a01-minimal-agent",
    },
    {
        "id": "a02", "badge": "A02", "cat": "core", "cat_label": "核心篇", "stage": "地基",
        "title": "Function Calling 与工具系统：让模型把事做对",
        "desc": "用注解与 JSON Schema 描述工具，做参数校验、错误回传、副作用分级与多工具并行。",
        "tags": ["Function Calling", "JSON Schema", "工具安全"],
        "file": "02-工具系统.html", "md": "02-工具系统.md", "module": "a02-tool-system",
    },
    {
        "id": "a03", "badge": "A03", "cat": "core", "cat_label": "核心篇", "stage": "地基",
        "title": "上下文工程与记忆：把对的信息放进有限的窗口",
        "desc": "消息序列、token 预算、滚动摘要、长期记忆与安全注入，让有限上下文承载对的信息。",
        "tags": ["Token 预算", "滚动摘要", "长期记忆"],
        "file": "03-上下文与记忆.html", "md": "03-上下文与记忆.md", "module": "a03-context-memory",
    },
    {
        "id": "a04", "badge": "A04", "cat": "core", "cat_label": "核心篇", "stage": "地基",
        "title": "RAG 实战：从切片到引用",
        "desc": "文档切分、Embedding、向量检索、重排与引用溯源，让回答有据可查。",
        "tags": ["切片", "向量检索", "引用溯源"],
        "file": "04-RAG.html", "md": "04-RAG.md", "module": "a04-rag",
    },
    {
        "id": "a05", "badge": "A05", "cat": "core", "cat_label": "核心篇", "stage": "推理与编排",
        "title": "规划与反思：让 Agent 会拆解、能停下、可验收",
        "desc": "Plan-and-Execute、Reflection、执行预算与死循环检测，让多步任务可推进、可验收。",
        "tags": ["Plan-and-Execute", "Reflection", "死循环检测"],
        "file": "05-规划与反思.html", "md": "05-规划与反思.md", "module": "a05-plan-reflect",
    },
    {
        "id": "a06", "badge": "A06", "cat": "core", "cat_label": "核心篇", "stage": "推理与编排",
        "title": "工作流 vs 自主 Agent：边界在哪",
        "desc": "状态机与图编排、确定性优先、人工审批暂停恢复与断点续跑，划清自主性的边界。",
        "tags": ["状态机", "Human-in-the-loop", "断点恢复"],
        "file": "06-工作流-vs-自主Agent.html", "md": "06-工作流-vs-自主Agent.md", "module": "a06-workflow",
    },
    {
        "id": "a08", "badge": "A08", "cat": "core", "cat_label": "核心篇", "stage": "工程化与生产",
        "title": "评测与可观测性：Agent 怎么算“好”",
        "desc": "规则与裁判评测、轨迹评估、Span 可观测性与 JUnit 5 harness，给 Agent 一个可度量的“好”。",
        "tags": ["LLM-as-judge", "轨迹评测", "Span"],
        "file": "08-评测.html", "md": "08-评测.md", "module": "a08-evals-observability",
    },
    {
        "id": "a09", "badge": "A09", "cat": "core", "cat_label": "核心篇", "stage": "工程化与生产",
        "title": "安全与护栏：模型能做的，系统未必该让做",
        "desc": "最小权限、审批门、脱敏、注入内容包装与命令白名单/隔离，把风险挡在工具落地之前。",
        "tags": ["Prompt Injection", "审批门", "命令沙箱"],
        "file": "09-安全.html", "md": "09-安全.md", "module": "a09-security",
    },
    {
        "id": "a10", "badge": "A10", "cat": "core", "cat_label": "核心篇", "stage": "工程化与生产",
        "title": "成本、性能与稳定性：又便宜又稳，才敢上线",
        "desc": "SSE 流式、超时重试、熔断降级、限流并发、缓存路由与 token 成本核算，搞定上线稳定性。",
        "tags": ["SSE 流式", "熔断降级", "成本核算"],
        "file": "10-稳定性.html", "md": "10-稳定性.md", "module": "a10-reliability",
    },
    {
        "id": "a12", "badge": "A12", "cat": "core", "cat_label": "核心篇", "stage": "实战与前沿",
        "title": "综合实战：用 Java 写一个 Coding Agent",
        "desc": "把前 11 篇装进 Coding Agent：工作区沙箱、原子补丁回滚、命令与 Git 工具、审批审计与 A8 评测。",
        "tags": ["工作区沙箱", "补丁回滚", "Coding Agent"],
        "file": "12-CodingAgent.html", "md": "12-CodingAgent.md", "module": "a12-coding-agent",
    },
    {
        "id": "a07", "badge": "A07", "cat": "ext", "cat_label": "扩展篇", "stage": "推理与编排",
        "title": "多 Agent 系统：分工、协作与代价",
        "desc": "Supervisor / Handoff、角色隔离、消息协议与失败传播，理解多 Agent 的协作方式与成本。",
        "tags": ["Supervisor", "Handoff", "A2A"],
        "file": "07-多Agent.html", "md": "07-多Agent.md", "module": "a07-multi-agent",
    },
    {
        "id": "a11", "badge": "A11", "cat": "ext", "cat_label": "扩展篇", "stage": "工程化与生产",
        "title": "框架选型与迁移：不重复造轮子，也不把轮子焊死在业务上",
        "desc": "Spring AI、LangChain4j、openai-java、ADK、Embabel、LangGraph4j 实测对照与迁移边界。",
        "tags": ["版本矩阵", "框架实验室", "迁移边界"],
        "file": "11-框架选型.html", "md": "11-框架选型.md", "module": "a11-frameworks",
    },
    {
        "id": "a13", "badge": "A13", "cat": "ext", "cat_label": "扩展篇", "stage": "实战与前沿",
        "title": "前沿与评估基准",
        "desc": "MCP / A2A / AG-UI 协议形状、多模态与 Computer Use 护栏、SWE-bench / τ-bench / WebArena 与 pass@k。",
        "tags": ["MCP / A2A / AG-UI", "Computer Use", "评估基准"],
        "file": "13-Frontier.html", "md": "13-Frontier.md", "module": "a13-frontier",
    },
    {
        "id": "x01", "badge": "X1", "cat": "extra", "cat_label": "番外", "stage": "MCP 服务端",
        "title": "MCP 服务端开发（Java）",
        "desc": "用 MCP Java SDK 2.2.1 暴露本地工具：stdio 与 Streamable HTTP、Host/Origin 校验与真实客户端验收。",
        "tags": ["MCP Java SDK", "stdio", "Streamable HTTP"],
        "file": "X1-MCPServer.html", "md": "X1-MCPServer.md", "module": "x01-mcp-server",
    },
    {
        "id": "x02", "badge": "X2", "cat": "extra", "cat_label": "番外", "stage": "JDK 21 并发",
        "title": "JDK 21 虚拟线程与结构化并发在 Agent 中的应用",
        "desc": "JDK 21 虚拟线程工具批次、Semaphore 限流与 StructuredTaskScope 扇出，看清并发模型与 preview 边界。",
        "tags": ["虚拟线程", "结构化并发", "Semaphore"],
        "file": "X2-JDK21.html", "md": "X2-JDK21.md", "module": "x02-jdk21-concurrency",
    },
]

ROUTES = [
    {
        "n": "01", "title": "地基", "color": "blue",
        "desc": "不靠框架，先把循环、工具、上下文与 RAG 亲手搭出来。",
        "ids": ["a01", "a02", "a03", "a04"],
    },
    {
        "n": "02", "title": "推理与编排", "color": "indigo",
        "desc": "从会调工具到能完成多步任务，理解自主性与确定性的边界。",
        "ids": ["a05", "a06", "a07"],
    },
    {
        "n": "03", "title": "工程化与生产", "color": "amber",
        "desc": "评测、安全、稳定性与框架选型，让 Agent 敢上线。",
        "ids": ["a08", "a09", "a10", "a11"],
    },
    {
        "n": "04", "title": "综合实战与前沿", "color": "green",
        "desc": "用一个 Coding Agent 串起前 11 篇，再看协议、基准与并发前沿。",
        "ids": ["a12", "a13", "x01", "x02"],
    },
]

GROUPS = [
    ("core", "核心篇", "先读主线：从 Agent 循环到 Coding Agent 综合实战"),
    ("ext", "扩展篇", "按需加餐：多 Agent、框架选型、前沿协议与评估基准"),
    ("extra", "番外", "两个深水区：MCP 服务端开发与 JDK 21 并发"),
]


def esc(s: str) -> str:
    return (s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace('"', "&quot;"))


def count_by_cat(items, cat):
    return sum(1 for item in items if item["cat"] == cat)


def build_routes() -> str:
    by_id = {a["id"]: a for a in ARTICLES}
    out = []
    for r in ROUTES:
        links = []
        for aid in r["ids"]:
            a = by_id[aid]
            links.append(
                f'<a class="pill" href="{esc(a["file"])}" title="{esc(a["title"])}">{esc(a["badge"])}</a>')
        out.append(
            f'<article class="route route--{r["color"]}">'
            f'<div class="route-top"><span class="route-num">STAGE {r["n"]}</span>'
            f'<span class="route-count">{len(r["ids"])} 篇</span></div>'
            f'<h3>{esc(r["title"])}</h3>'
            f'<p>{esc(r["desc"])}</p>'
            f'<div class="route-links" aria-label="阶段篇目">{"".join(links)}</div>'
            f'</article>')
    return "".join(out)


def build_cards() -> str:
    groups_html = []
    for cat, label, desc in GROUPS:
        items = [a for a in ARTICLES if a["cat"] == cat]
        cards = []
        for a in items:
            tags = "".join(f'<span class="tag">{esc(t)}</span>' for t in a["tags"])
            search_text = " ".join([
                a["id"], a["badge"], a["cat_label"], a["stage"], a["title"], a["desc"],
                " ".join(a["tags"]), a["module"], "核心篇" if cat == "core" else "",
                "扩展篇" if cat == "ext" else "", "番外" if cat == "extra" else "",
            ]).lower()
            gh = f'{REPO}/tree/main/{a["module"]}'
            cards.append(
                f'<article class="card article-card cat-{cat}" data-cat="{cat}" '
                f'data-search="{esc(search_text)}">'
                f'<div class="card-top"><span class="badge">{esc(a["badge"])}</span>'
                f'<span class="stage-tag">{esc(a["stage"])}</span>'
                f'<span class="module" title="{esc(a["module"])}">{esc(a["module"])}</span></div>'
                f'<h4><a href="{esc(a["file"])}">{esc(a["title"])}</a></h4>'
                f'<p>{esc(a["desc"])}</p>'
                f'<div class="tags">{tags}</div>'
                f'<div class="card-foot">'
                f'<a class="read" href="{esc(a["file"])}">阅读文章 <span aria-hidden="true">→</span></a>'
                f'<a class="sub-link" href="{esc(a["md"])}">Markdown</a>'
                f'<a class="sub-link" href="{esc(gh)}" target="_blank" rel="noopener">示例源码 <span aria-hidden="true">↗</span></a>'
                f'</div></article>')
        groups_html.append(
            f'<section class="group" data-group="{cat}" aria-labelledby="group-{cat}">'
            f'<div class="group-head"><h3 id="group-{cat}">{esc(label)}</h3>'
            f'<span class="count">{len(items)} 篇</span></div>'
            f'<p class="group-desc">{esc(desc)}</p>'
            f'<div class="cards">{"".join(cards)}</div></section>')
    return "".join(groups_html)


HTML_TEMPLATE = r"""<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="theme-color" content="#141126">
<title>Java Agent 开发实战 · 系列索引</title>
<meta name="description" content="Java Agent 开发实战系列索引：15 篇文章与 15 个可运行 Maven 示例，覆盖 Agent 循环、工具、上下文、RAG、评测、安全、稳定性、Coding Agent、MCP 服务端与 JDK 21 并发。">
<style>
:root{
  --bg:#f5f3ff; --paper:#fff; --ink:#1f1a3d; --sub:#5b5575; --faint:#8b86a3;
  --line:#ddd8f0; --soft-line:#ece7fb; --accent:#4b3f9e; --accent-2:#7c6bd6;
  --dark:#141126; --amber:#a85b0a; --green:#0f6e66; --red:#a32b2b; --blue:#2a4f8f;
  --sans:-apple-system,BlinkMacSystemFont,"PingFang SC","Hiragino Sans GB","Microsoft YaHei","Helvetica Neue",sans-serif;
  --mono:"SF Mono",Menlo,Consolas,"Liberation Mono",monospace;
}
*{box-sizing:border-box}
html{scroll-behavior:smooth}
body{margin:0;background:var(--bg);color:var(--ink);font-family:var(--sans);line-height:1.65;-webkit-font-smoothing:antialiased;text-rendering:optimizeLegibility}
a{color:inherit;text-decoration:none}
button{font-family:inherit}
.wrap{width:min(1120px,calc(100% - 40px));margin-inline:auto}
.sr-only{position:absolute;width:1px;height:1px;padding:0;margin:-1px;overflow:hidden;clip:rect(0,0,0,0);white-space:nowrap;border:0}
[hidden]{display:none!important}

/* Hero */
.hero{position:relative;overflow:hidden;background:var(--dark);color:#f4f2ff;padding:22px 0 66px}
.hero::before{content:"";position:absolute;inset:0;background-image:linear-gradient(rgba(124,107,214,.10) 1px,transparent 1px),linear-gradient(90deg,rgba(124,107,214,.10) 1px,transparent 1px);background-size:48px 48px;pointer-events:none}
.hero::after{content:"";position:absolute;width:680px;height:680px;right:-180px;top:-280px;background:radial-gradient(circle,rgba(124,107,214,.30),rgba(124,107,214,0) 66%);pointer-events:none}
.hero .wrap{position:relative;z-index:1}
.hero-top{display:flex;align-items:center;justify-content:space-between;gap:16px}
.brand{display:inline-flex;align-items:center;gap:11px;font-weight:700;letter-spacing:.03em;font-size:15px;color:#f4f2ff}
.brand-mark{display:inline-grid;place-items:center;width:30px;height:30px;border-radius:9px;background:var(--accent-2);color:#fff;font:800 14px/1 var(--mono);box-shadow:0 0 0 4px rgba(124,107,214,.16)}
.top-links{display:flex;flex-wrap:wrap;gap:18px;font-size:13px;color:#c9c4df}
.top-links a:hover{color:#fff}
.top-links a:focus-visible,.btn:focus-visible,.pill:focus-visible,.filter:focus-visible,.search input:focus-visible,.card a:focus-visible,.footer a:focus-visible{outline:2px solid #c9bdf7;outline-offset:3px}
.hero-grid{display:grid;grid-template-columns:minmax(0,1.28fr) minmax(300px,.72fr);gap:46px;align-items:center;padding-top:48px}
.eyebrow{margin:0;color:#b9aef0;font-size:12px;font-weight:700;letter-spacing:.16em;text-transform:uppercase}
.hero h1{margin:14px 0 18px;font-size:clamp(34px,5vw,58px);line-height:1.15;letter-spacing:-.025em;font-weight:800;color:#fff}
.hero h1 span{color:#c9bdf7}
.hero-lead{margin:0 0 26px;max-width:640px;font-size:clamp(15.5px,1.7vw,18px);line-height:1.75;color:#c9c4df}
.hero-actions{display:flex;flex-wrap:wrap;gap:11px;margin-bottom:22px}
.btn{display:inline-flex;align-items:center;justify-content:center;gap:8px;min-height:44px;padding:10px 18px;border-radius:11px;border:1px solid transparent;font-size:14px;font-weight:700;transition:transform .15s ease,background .15s ease,border-color .15s ease}
.btn:hover{transform:translateY(-1px)}
.btn-primary{background:var(--accent-2);color:#fff;box-shadow:0 10px 24px -12px rgba(124,107,214,.9)}
.btn-primary:hover{background:#8b7ae0}
.btn-ghost{background:rgba(244,242,255,.045);border-color:rgba(221,216,240,.22);color:#f4f2ff}
.btn-ghost:hover{background:rgba(244,242,255,.09);border-color:rgba(221,216,240,.38)}
.hero-meta{margin:0;font-size:12.5px;color:#9791b3}
.overview{background:rgba(28,24,52,.84);border:1px solid rgba(221,216,240,.17);border-radius:20px;padding:22px;box-shadow:0 30px 60px -40px rgba(0,0,0,.8)}
.overview-head{display:flex;align-items:center;gap:8px;margin-bottom:14px;color:#ded9f6;font-size:13px;font-weight:700;letter-spacing:.04em}
.overview-head .dot{width:7px;height:7px;border-radius:50%;background:#7c6bd6;box-shadow:0 0 0 4px rgba(124,107,214,.18)}
.overview-head .ver{margin-left:auto;font:11px/1 var(--mono);color:#9b94ba;border:1px solid rgba(221,216,240,.16);border-radius:999px;padding:4px 8px}
.stats{display:grid;grid-template-columns:1fr 1fr;gap:10px}
.stat{padding:13px 14px;border:1px solid rgba(221,216,240,.13);border-radius:12px;background:rgba(20,17,38,.50)}
.stat strong{display:block;color:#fff;font-size:28px;line-height:1.1;font-variant-numeric:tabular-nums;letter-spacing:-.01em}
.stat span{display:block;margin-top:6px;font-size:12px;line-height:1.5;color:#a9a2c5}
.overview-note{margin:14px 0 0;font-size:12px;line-height:1.65;color:#9891b5}

main{padding:38px 0 58px}
.section-kicker{margin:0;color:var(--accent);font-size:11.5px;font-weight:700;letter-spacing:.16em;text-transform:uppercase}
.section-head{display:flex;align-items:flex-end;justify-content:space-between;gap:16px;margin:0 0 18px}
.section-head h2{margin:6px 0 0;font-size:clamp(24px,3vw,30px);line-height:1.3;letter-spacing:-.015em}
.section-desc{margin:7px 0 0;max-width:660px;color:var(--sub);font-size:14px;line-height:1.7}
section[id]{scroll-margin-top:18px}

/* Routes */
.routes{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:14px;margin:0 0 40px}
.route{position:relative;overflow:hidden;background:var(--paper);border:1px solid var(--line);border-radius:16px;padding:18px 18px 16px;box-shadow:0 1px 0 rgba(31,26,61,.03)}
.route::before{content:"";position:absolute;left:0;top:0;bottom:0;width:4px;background:var(--rc)}
.route--blue{--rc:var(--blue);--rbg:#eef3ff}
.route--indigo{--rc:var(--accent);--rbg:#f1eeff}
.route--amber{--rc:var(--amber);--rbg:#fff5e8}
.route--green{--rc:var(--green);--rbg:#edf8f5}
.route-top{display:flex;align-items:center;justify-content:space-between;gap:8px;margin-bottom:10px}
.route-num{font:700 11px/1 var(--mono);letter-spacing:.08em;color:var(--rc);background:var(--rbg);padding:5px 7px;border-radius:6px}
.route-count{font-size:12px;color:var(--faint)}
.route h3{margin:0 0 7px;font-size:18px;line-height:1.35}
.route p{margin:0 0 14px;min-height:63px;color:var(--sub);font-size:13.2px;line-height:1.62}
.route-links{display:flex;flex-wrap:wrap;gap:6px}
.pill{display:inline-flex;align-items:center;justify-content:center;min-width:36px;padding:4px 8px;border:1px solid var(--line);border-radius:6px;background:#faf9ff;color:var(--accent);font:700 11.5px/1 var(--mono);transition:background .15s ease,color .15s ease,border-color .15s ease}
.pill:hover{background:var(--accent);border-color:var(--accent);color:#fff}

/* Directory */
.directory{background:var(--paper);border:1px solid var(--line);border-radius:22px;padding:clamp(18px,3vw,30px);box-shadow:0 26px 60px -42px rgba(75,63,158,.38)}
.dir-head{display:flex;flex-wrap:wrap;align-items:flex-end;justify-content:space-between;gap:18px;margin-bottom:16px}
.dir-head h2{margin:6px 0 0;font-size:clamp(24px,3vw,30px);line-height:1.3;letter-spacing:-.015em}
.tools{display:flex;flex-wrap:wrap;align-items:center;gap:9px}
.filters{display:inline-flex;flex-wrap:wrap;gap:3px;padding:4px;border:1px solid var(--line);border-radius:11px;background:var(--bg)}
.filter{display:inline-flex;align-items:center;gap:6px;border:0;border-radius:8px;background:transparent;color:var(--sub);padding:7px 10px;font-size:12.8px;font-weight:600;cursor:pointer;transition:background .15s ease,color .15s ease,box-shadow .15s ease}
.filter b{font:600 10.5px/1 var(--mono);opacity:.65}
.filter:hover{color:var(--accent)}
.filter[aria-pressed="true"]{background:#fff;color:var(--accent);box-shadow:0 1px 4px rgba(31,26,61,.12)}
.search{position:relative;flex:1 1 230px;min-width:210px;max-width:330px}
.search svg{position:absolute;left:11px;top:50%;transform:translateY(-50%);width:15px;height:15px;color:var(--faint);pointer-events:none}
.search input{width:100%;min-height:40px;padding:8px 12px 8px 34px;border:1px solid var(--line);border-radius:10px;background:#fbfaff;color:var(--ink);font:inherit;font-size:13px}
.search input::placeholder{color:#9b96b0}
.search input:focus{border-color:var(--accent-2);background:#fff}
.dir-meta{display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;gap:8px;margin:0 0 22px;color:var(--faint);font-size:12.5px}
.group{margin-top:27px}
.group:first-of-type{margin-top:0}
.group-head{display:flex;align-items:center;gap:10px}
.group-head h3{margin:0;color:var(--accent);font-size:13.5px;font-weight:700;letter-spacing:.05em}
.group-head .count{font-size:12px;color:var(--faint)}
.group-head::after{content:"";flex:1;height:1px;background:var(--line)}
.group-desc{margin:5px 0 13px;color:var(--sub);font-size:12.8px}
.cards{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:14px}
.card{position:relative;display:flex;flex-direction:column;min-height:188px;padding:17px 18px 13px;border:1px solid var(--line);border-radius:16px;background:linear-gradient(180deg,#fff 0%,#fdfcff 100%);transition:transform .16s ease,box-shadow .16s ease,border-color .16s ease}
.card:hover{transform:translateY(-2px);border-color:#c8bfea;box-shadow:0 16px 34px -24px rgba(75,63,158,.55)}
.card-top{display:flex;align-items:center;gap:8px;margin-bottom:9px;min-width:0}
.badge{display:inline-flex;align-items:center;justify-content:center;flex:none;padding:6px 8px;border-radius:7px;background:var(--accent);color:#fff;font:700 11.5px/1 var(--mono);letter-spacing:.02em}
.cat-ext .badge{background:var(--blue)}
.cat-extra .badge{background:var(--green)}
.stage-tag{flex:none;padding:3px 8px;border:1px solid #e3ddff;border-radius:999px;background:#f1eeff;color:#6557bd;font-size:11.3px;font-weight:600;line-height:1.45}
.module{margin-left:auto;overflow:hidden;color:var(--faint);font:11.2px/1.3 var(--mono);white-space:nowrap;text-overflow:ellipsis;max-width:46%}
.card h4{margin:0 0 7px;font-size:17.2px;line-height:1.45;letter-spacing:-.005em}
.card h4 a{transition:color .15s ease}
.card:hover h4 a{color:var(--accent)}
.card p{margin:0 0 12px;color:var(--sub);font-size:13.4px;line-height:1.68}
.tags{display:flex;flex-wrap:wrap;gap:6px;margin-bottom:13px}
.tag{padding:2px 7px;border:1px solid var(--soft-line);border-radius:5px;background:#f8f6ff;color:#6b6488;font-size:11.2px;line-height:1.5}
.card-foot{display:flex;flex-wrap:wrap;align-items:center;gap:12px;margin-top:auto;padding-top:10px;border-top:1px dashed #e7e2f5;font-size:12.5px}
.read{display:inline-flex;align-items:center;gap:5px;color:var(--accent);font-weight:700}
.read:hover{color:var(--blue)}
.read:focus-visible{outline-offset:2px}
.sub-link{color:var(--faint)}
.sub-link:hover{color:var(--accent);text-decoration:underline;text-underline-offset:3px}
.empty{margin:24px 0 4px;padding:22px;border:1px dashed var(--line);border-radius:12px;background:#fbfaff;color:var(--sub);font-size:13.5px;text-align:center}

/* Project */
.project{display:grid;grid-template-columns:minmax(0,1.05fr) minmax(0,.95fr);gap:26px;align-items:start;margin-top:38px;padding:clamp(20px,3vw,30px);border:1px solid var(--line);border-radius:22px;background:linear-gradient(135deg,#fbfaff 0%,#f1edff 100%)}
.project h2{margin:6px 0 12px;font-size:clamp(22px,2.8vw,28px);line-height:1.35;letter-spacing:-.01em}
.project-copy>p{margin:0 0 18px;color:var(--sub);font-size:14px;line-height:1.75}
.project-copy code,.code-note code{font-family:var(--mono);font-size:.9em;padding:1px 5px;border-radius:4px;background:rgba(75,63,158,.08);color:#3e327f}
.facts{display:grid;gap:10px;margin:0;padding:0;list-style:none}
.facts li{display:flex;gap:12px;align-items:baseline;flex-wrap:wrap;padding:11px 13px;border:1px solid rgba(221,216,240,.8);border-radius:11px;background:rgba(255,255,255,.62)}
.facts strong{flex:none;min-width:112px;color:var(--ink);font-size:13px}
.facts span{color:var(--sub);font-size:12.8px;line-height:1.55}
.code-card{border-radius:16px;background:#171430;border:1px solid #2f2958;overflow:hidden;box-shadow:0 20px 44px -28px rgba(23,20,48,.8)}
.code-head{display:flex;align-items:center;justify-content:space-between;padding:11px 15px;border-bottom:1px solid rgba(221,216,240,.13);color:#cfc8ec;font-size:12px;font-weight:600;letter-spacing:.03em}
.code-head .lang{font:11px/1 var(--mono);color:#8d86ae}
.code-card pre{margin:0;padding:17px 16px 14px;overflow-x:auto;color:#e8e4fb;font:12.5px/1.85 var(--mono);tab-size:2}
.code-note{margin:0;padding:0 16px 16px;color:#a9a2c5;font-size:12px;line-height:1.7}
.code-note code{background:rgba(221,216,240,.11);color:#d9d2f5}
.code-note a{color:#c9bdf7;border-bottom:1px solid rgba(201,189,247,.4)}

/* Footer */
.footer{margin-top:0;padding:26px 0 34px;border-top:1px solid var(--line);color:var(--faint);font-size:12.5px}
.footer-in{display:flex;flex-wrap:wrap;align-items:center;justify-content:space-between;gap:12px}
.footer p{margin:0}
.footer strong{color:var(--sub);font-weight:600}
.footer-links{display:flex;flex-wrap:wrap;gap:16px}
.footer-links a:hover{color:var(--accent)}
.footer-links a:focus-visible{outline:2px solid var(--accent-2);outline-offset:3px}

@media (max-width:980px){
  .hero-grid{grid-template-columns:1fr;gap:30px;padding-top:38px}
  .overview{max-width:520px}
  .routes{grid-template-columns:repeat(2,minmax(0,1fr))}
  .route p{min-height:0}
  .project{grid-template-columns:1fr}
}
@media (max-width:700px){
  .wrap{width:min(100% - 28px,1120px)}
  .hero{padding:18px 0 40px}
  .hero-top{flex-wrap:wrap}
  .hero-grid{padding-top:30px}
  .hero-actions{gap:8px}
  .btn{flex:1 1 auto}
  .stats{grid-template-columns:1fr 1fr}
  .cards{grid-template-columns:1fr}
  .card{min-height:0}
  .directory{padding:18px 15px;border-radius:18px}
  .dir-head{align-items:flex-start}
  .tools{width:100%}
  .search{max-width:none;flex-basis:100%}
  .filters{width:100%;justify-content:space-between}
  .filter{flex:1 1 auto;justify-content:center;padding:8px 6px}
  .card-top{flex-wrap:wrap}
  .module{margin-left:0;max-width:100%}
  .project{padding:19px 16px;border-radius:18px}
  .facts strong{min-width:0;width:100%}
  .code-card pre{white-space:pre-wrap;overflow-wrap:anywhere;overflow-x:visible}
  .footer{padding-bottom:26px}
}
@media (max-width:480px){
  .routes{grid-template-columns:1fr}
  .hero h1{font-size:33px}
  .hero-lead{font-size:15px}
  .stats{grid-template-columns:1fr 1fr}
  .stat strong{font-size:25px}
  .top-links{gap:12px}
  .card{padding:16px 15px 12px}
  .card h4{font-size:16.5px}
  .card-foot{gap:10px}
}
@media (prefers-reduced-motion:reduce){
  html{scroll-behavior:auto}
  *,*::before,*::after{transition:none!important;animation:none!important}
}
</style>
</head>
<body id="top">
<header class="hero">
  <div class="wrap">
    <div class="hero-top">
      <a class="brand" href="index.html" aria-label="Java Agent 开发实战索引首页"><span class="brand-mark" aria-hidden="true">A</span><span>Java Agent 开发实战</span></a>
      <nav class="top-links" aria-label="快速链接">
        <a href="00-系列总纲.md">系列总纲</a>
        <a href="https://github.com/kennethfan/java-agent-demos" target="_blank" rel="noopener">示例代码 <span aria-hidden="true">↗</span></a>
      </nav>
    </div>
    <div class="hero-grid">
      <div class="hero-copy">
        <p class="eyebrow">JAVA AGENT 开发实战 · 系列索引</p>
        <h1>从一次模型调用，<br><span>到能交付的 Agent 系统</span></h1>
        <p class="hero-lead">15 篇实战文章 + 15 个可运行 Maven 示例：从手写 Agent 循环、工具与上下文，到评测、安全、稳定性、Coding Agent、MCP 服务端与 JDK 21 并发。</p>
        <div class="hero-actions">
          <a class="btn btn-primary" href="01-Agent的本质.html">从第 1 篇开始 <span aria-hidden="true">→</span></a>
          <a class="btn btn-ghost" href="#routes">查看学习路线 <span aria-hidden="true">↓</span></a>
          <a class="btn btn-ghost" href="https://github.com/kennethfan/java-agent-demos" target="_blank" rel="noopener">示例代码 <span aria-hidden="true">↗</span></a>
        </div>
        <p class="hero-meta">Java 后端实战向 · JDK 17 主线 / JDK 21 番外 · Maven 多模块共享 agent-core · 默认 DeepSeek / OpenAI 兼容协议</p>
      </div>
      <aside class="overview" aria-label="系列一览">
        <div class="overview-head"><span class="dot" aria-hidden="true"></span>系列一览<span class="ver">v1.16</span></div>
        <div class="stats">
          <div class="stat"><strong>15</strong><span>13 正篇 + 2 番外</span></div>
          <div class="stat"><strong>166</strong><span>默认离线测试 · JDK 17 根聚合</span></div>
          <div class="stat"><strong>181</strong><span>全量离线测试（加实验室 6 与 X2 9）</span></div>
          <div class="stat"><strong>4</strong><span>学习阶段 · 地基到前沿</span></div>
        </div>
        <p class="overview-note">JDK 由 jenv 管理：17 为主线，X2 需 JDK 21；离线测试不需要 API Key，真实模型入口通过环境变量配置。</p>
      </aside>
    </div>
  </div>
</header>

<main>
  <div class="wrap">
    <section id="routes" aria-labelledby="routes-title">
      <div class="section-head">
        <div>
          <p class="section-kicker">READING PATH</p>
          <h2 id="routes-title">推荐学习路线</h2>
          <p class="section-desc">按四个阶段推进；扩展篇与番外穿插在对应阶段，按需选读。点击编号直接进入文章。</p>
        </div>
      </div>
      <div class="routes"><!--ROUTES--></div>
    </section>

    <section class="directory" id="directory" aria-labelledby="directory-title">
      <div class="dir-head">
        <div>
          <p class="section-kicker">DIRECTORY</p>
          <h2 id="directory-title">全部篇目</h2>
          <p class="section-desc">点击标题阅读 HTML；Markdown 为发布稿；示例源码链接到 GitHub 对应模块。</p>
        </div>
        <div class="tools">
          <div class="filters" role="group" aria-label="按系列分类筛选">
            <button class="filter" type="button" data-filter="all" aria-pressed="true">全部 <b>15</b></button>
            <button class="filter" type="button" data-filter="core" aria-pressed="false">核心篇 <b>10</b></button>
            <button class="filter" type="button" data-filter="ext" aria-pressed="false">扩展篇 <b>3</b></button>
            <button class="filter" type="button" data-filter="extra" aria-pressed="false">番外 <b>2</b></button>
          </div>
          <div class="search" role="search">
            <label class="sr-only" for="search">搜索文章</label>
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><circle cx="11" cy="11" r="7"></circle><path d="m20 20-3.2-3.2"></path></svg>
            <input id="search" type="search" placeholder="搜索标题、关键词或模块（按 / 聚焦）" autocomplete="off">
          </div>
        </div>
      </div>
      <div class="dir-meta">
        <span>10 核心篇 · 3 扩展篇 · 2 番外 · 按类型分组，组内按篇目顺序</span>
        <span id="visible-count" aria-live="polite">显示 15 / 15 篇</span>
      </div>
      <div class="groups"><!--GROUPS--></div>
      <p class="empty" id="empty" hidden>没有匹配的篇目，换个关键词或筛选条件试试。</p>
    </section>

    <section class="project" id="project" aria-labelledby="project-title">
      <div class="project-copy">
        <p class="section-kicker">PROJECT &amp; CONVENTIONS</p>
        <h2 id="project-title">一个多模块 Maven 仓库，离线可验</h2>
        <p>所有示例共享 <code>agent-core</code>，默认模型 DeepSeek（OpenAI 兼容协议，通过环境变量配置）；除真实模型入口外，测试不访问外网、不需要 Key。</p>
        <ul class="facts">
          <li><strong>JDK 17 主线</strong><span>jenv 管理多版本；X2 仅 JDK 21 profile 激活（虚拟线程 + preview 结构化并发）</span></li>
          <li><strong>Maven 3.9+</strong><span>根聚合 166 个默认离线测试；加六个框架实验室与 X2 共 181 个</span></li>
          <li><strong>代码即示例</strong><span>每个篇目一个独立模块；示例代码仓库为 MIT 许可</span></li>
        </ul>
      </div>
      <div class="code-card" aria-label="快速开始命令">
        <div class="code-head"><span>快速开始</span><span class="lang">bash</span></div>
        <pre><code>git clone https://github.com/kennethfan/java-agent-demos.git
cd java-agent-demos
mvn -q test        # 首次需联网解析依赖
mvn -q -o test     # 依赖缓存后离线运行</code></pre>
        <p class="code-note">离线测试不需要 <code>LLM_API_KEY</code>。真实模型入口、X1/X2 与实验室运行方式见 <a href="README.md">README</a> 与各模块 README。</p>
      </div>
    </section>
  </div>
</main>

<footer class="footer">
  <div class="wrap footer-in">
    <p><strong>Java Agent 开发实战</strong> · 13 正篇 + 2 番外 · v1.16 · 2026-12-22</p>
    <p class="footer-links">
      <a href="00-系列总纲.md">系列总纲</a>
      <a href="README.md">构建说明</a>
      <a href="https://github.com/kennethfan/java-agent-series" target="_blank" rel="noopener">文章 GitHub <span aria-hidden="true">↗</span></a>
      <a href="https://github.com/kennethfan/java-agent-demos" target="_blank" rel="noopener">示例代码 <span aria-hidden="true">↗</span></a>
      <a href="#top">回到顶部 <span aria-hidden="true">↑</span></a>
    </p>
  </div>
</footer>

<script>
(function () {
  var cards = Array.prototype.slice.call(document.querySelectorAll('.article-card'));
  var groups = Array.prototype.slice.call(document.querySelectorAll('.group'));
  var filters = Array.prototype.slice.call(document.querySelectorAll('.filter'));
  var search = document.getElementById('search');
  var countEl = document.getElementById('visible-count');
  var empty = document.getElementById('empty');
  var activeCat = 'all';

  function apply() {
    var q = search ? search.value.trim().toLowerCase() : '';
    var shown = 0;
    cards.forEach(function (card) {
      var okCat = activeCat === 'all' || card.getAttribute('data-cat') === activeCat;
      var okQ = !q || (card.getAttribute('data-search') || '').indexOf(q) !== -1;
      var ok = okCat && okQ;
      card.hidden = !ok;
      if (ok) shown++;
    });
    groups.forEach(function (group) {
      var any = group.querySelector('.article-card:not([hidden])');
      group.hidden = !any;
    });
    if (countEl) countEl.textContent = '显示 ' + shown + ' / ' + cards.length + ' 篇';
    if (empty) empty.hidden = shown !== 0;
  }

  filters.forEach(function (btn) {
    btn.addEventListener('click', function () {
      activeCat = btn.getAttribute('data-filter');
      filters.forEach(function (b) {
        b.setAttribute('aria-pressed', String(b === btn));
      });
      apply();
    });
  });

  if (search) {
    search.addEventListener('input', apply);
    search.addEventListener('keydown', function (e) {
      if (e.key === 'Escape') {
        search.value = '';
        apply();
        search.blur();
      }
    });
  }

  document.addEventListener('keydown', function (e) {
    var el = document.activeElement;
    var typing = el && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA' || el.isContentEditable);
    if (e.key === '/' && !typing && search) {
      e.preventDefault();
      search.focus();
    }
  });

  apply();
})();
</script>
</body>
</html>
"""


def check_links():
    errors = []
    for a in ARTICLES:
        for key in ("file", "md", "module"):
            value = a[key]
            path = BASE / value if key != "module" else BASE / "demos" / value
            if not path.exists():
                errors.append(f'{a["badge"]} {key} 不存在: {path}')
    for name in ("00-系列总纲.md", "README.md"):
        if not (BASE / name).exists():
            errors.append(f"缺少 {name}")
    return errors


def main():
    errors = check_links()
    if errors:
        for e in errors:
            print("ERROR:", e)
        raise SystemExit(1)
    routes = build_routes()
    cards = build_cards()
    html = (HTML_TEMPLATE
            .replace("<!--ROUTES-->", routes)
            .replace("<!--GROUPS-->", cards))
    OUT.write_text(html, encoding="utf-8")
    print(f"wrote {OUT.relative_to(BASE.parent)} ({OUT.stat().st_size / 1024:.1f} KB)")
    print(f"articles={len(ARTICLES)} core={count_by_cat(ARTICLES, 'core')} "
          f"ext={count_by_cat(ARTICLES, 'ext')} extra={count_by_cat(ARTICLES, 'extra')}")


if __name__ == "__main__":
    main()
