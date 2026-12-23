# Java Agent 开发实战系列 · 构建说明

本目录存放系列文章、配图与示例工程。系列索引页见 [index.html](./index.html)，总纲见 [00-系列总纲.md](./00-系列总纲.md)。

- **在线索引页（GitHub Pages）**：<https://kennethfan.github.io/java-agent-series/>
- **文章仓库（含文章、配图、索引与 `demos/` 源码快照）**：<https://github.com/kennethfan/java-agent-series>
- **示例代码独立仓库（仅 `demos/`，MIT）**：<https://github.com/kennethfan/java-agent-demos>

---

## 目录结构

```
java-agent-series/
├── index.html                    # 系列索引页（由 build_index_html.py 生成）
├── 00-系列总纲.md
├── 01-Agent的本质.src.md / .md / .html
├── 01-Agent的本质-figs/            # A1 配图目录
│   ├── code-1..N.png              # 代码截图（原宽幅样式，一个代码块一张）
│   ├── fig1..figN.png             # 内容配图（560px 竖排 @2x）
│   ├── fig*.svg                   # 配图源文件
│   ├── web/*.jpg                  # 压缩版（HTML 引用）
│   └── a1-cover-*.png             # 封面 1880×800 + 1080×460
├── 02-工具系统.src.md / .md / .html
├── 02-工具系统-figs/               # A2 配图目录（同规则，封面 a2-cover-*）
├── 03-上下文与记忆.src.md / .md / .html
├── 03-上下文与记忆-figs/           # A3 配图目录（同规则，封面 a3-cover-*）
├── 04-RAG.src.md / .md / .html
├── 04-RAG-figs/                    # A4 配图目录（同规则，封面 a4-cover-*）
├── 05-规划与反思.src.md / .md / .html
├── 05-规划与反思-figs/             # A5 配图目录（同规则，封面 a5-cover-*）
├── 06-工作流-vs-自主Agent.src.md / .md / .html
├── 06-工作流-vs-自主Agent-figs/     # A6 配图目录（同规则，封面 a6-cover-*）
├── 07-多Agent.src.md / .md / .html
├── 07-多Agent-figs/                 # A7 配图目录（同规则，封面 a7-cover-*）
├── 08-评测.src.md / .md / .html
├── 08-评测-figs/                    # A8 配图目录（同规则，封面 a8-cover-*）
├── 09-安全.src.md / .md / .html
├── 09-安全-figs/                    # A9 配图目录（同规则，封面 a9-cover-*）
├── 10-稳定性.src.md / .md / .html
├── 10-稳定性-figs/                  # A10 配图目录（同规则，封面 a10-cover-*）
├── 11-框架选型.src.md / .md / .html
├── 11-框架选型-figs/                # A11 配图目录（同规则，封面 a11-cover-*）
├── 12-CodingAgent.src.md / .md / .html
├── 12-CodingAgent-figs/             # A12 配图目录（同规则，封面 a12-cover-*）
├── 13-Frontier.src.md / .md / .html
├── 13-Frontier-figs/                # A13 配图目录（同规则，封面 a13-cover-*）
├── X1-MCPServer.src.md / .md / .html
├── X1-MCPServer-figs/               # X1 配图目录（同规则，封面 x01-cover-*）
├── X2-JDK21.src.md / .md / .html
├── X2-JDK21-figs/                   # X2 配图目录（同规则，封面 x02-cover-*）
├── build_agent_code.py            # 源稿代码块 → code-N.png（一对一）
├── build_agent_md.py              # .src.md → .md（代码块替换为图片引用）
├── build_index_html.py            # 生成 index.html：校验文章/模块链接，输出筛选+搜索导航页
├── check_links.py                 # 离线检查 Markdown/HTML 本地链接、锚文本与 NUL 乱码
├── build_a1_html.py / build_a2_html.py / build_a3_html.py / build_a4_html.py / build_a5_html.py / build_a6_html.py / build_a7_html.py / build_a8_html.py / build_a9_html.py / build_a10_html.py / build_a11_html.py / build_a12_html.py / build_a13_html.py / build_x01_html.py / build_x02_html.py
├── gen_a1_figs.py / gen_a2_figs.py / gen_a3_figs.py / gen_a4_figs.py / gen_a5_figs.py / gen_a6_figs.py / gen_a7_figs.py / gen_a8_figs.py / gen_a9_figs.py / gen_a10_figs.py / gen_a11_figs.py / gen_a12_figs.py / gen_a13_figs.py / gen_x01_figs.py / gen_x02_figs.py
├── gen_a1_cover.py / gen_a2_cover.py / gen_a3_cover.py / gen_a4_cover.py / gen_a5_cover.py / gen_a6_cover.py / gen_a7_cover.py / gen_a8_cover.py / gen_a9_cover.py / gen_a10_cover.py / gen_a11_cover.py / gen_a12_cover.py / gen_a13_cover.py / gen_x01_cover.py / gen_x02_cover.py
├── render_figs.js                 # Playwright 把 SVG 渲染为 2x PNG
└── demos/                         # 单仓多模块 Maven 示例工程
    ├── pom.xml
    ├── agent-core/
    ├── a01-minimal-agent/
    ├── a02-tool-system/
    ├── a03-context-memory/
    ├── a04-rag/
    ├── a05-plan-reflect/
    ├── a06-workflow/
    ├── a07-multi-agent/
    ├── a08-evals-observability/
    ├── a09-security/
    ├── a10-reliability/
    ├── a11-frameworks/            # 版本矩阵内核 + labs/ 六个独立框架实验室
    ├── a12-coding-agent/
    ├── a13-frontier/
    ├── x01-mcp-server/            # MCP 服务端：stdio + Streamable HTTP（独立于 agent-core）
    └── x02-jdk21-concurrency/     # JDK 21 profile 才激活：虚拟线程 + StructuredTaskScope（preview）
```

**每篇文章使用自己独立的 `<篇目>-figs/` 目录**，互不干扰。

---

## 双文件约定（重要）

| 文件 | 内容 | 用途 |
|---|---|---|
| `<篇目>.src.md` | **保留代码块原文** | 唯一可信源，用于重建一切产物 |
| `<篇目>.md` | 代码块已替换为 `![代码 N](...)` | 对外发布、构建 HTML |

不要直接改 `.md` 里的代码区域——要改代码/示例，先改 `.src.md`（以及 `demos/` 工程），再按顺序重跑代码截图、转换脚本与 HTML。

> 2026-12-22：内容配图改为 **560px 竖排单栏**以适配微信公众号手机端；**代码截图按用户要求保持原宽幅样式，不放大、不折行，一个代码块一张图**。要改代码/示例，先改 `.src.md`（以及 `demos/` 工程），再按顺序重跑代码截图、转换脚本与 HTML。

---

## 一键重建 A1 产物

```bash
cd java-agent-series

# 1. 代码截图（先清空本篇旧 code-*.png，再全量生成；一个代码块一张）
python3 build_agent_code.py 01-Agent的本质

# 2. 源稿转发布稿（.src.md → .md，代码块一对一替换为 code-N.png）
python3 build_agent_md.py 01-Agent的本质

# 3. 内容配图（SVG → PNG → web JPG）
python3 gen_a1_figs.py

# 4. 公众号 HTML
python3 build_a1_html.py

# 5. 封面（1880×800 + 1080×460）
python3 gen_a1_cover.py
```

脚本均为幂等重建；`build_agent_code.py` 会先清空本篇旧 `code-*.png`，杜绝补写章节后编号错乱覆盖（沿用 Redis 系列踩过的坑）。

### 一键重建 A2 产物

```bash
cd java-agent-series

python3 build_agent_code.py 02-工具系统
python3 build_agent_md.py 02-工具系统
python3 gen_a2_figs.py
python3 build_a2_html.py
python3 gen_a2_cover.py
```

### 一键重建 A3 产物

```bash
cd java-agent-series

python3 build_agent_code.py 03-上下文与记忆
python3 build_agent_md.py 03-上下文与记忆
python3 gen_a3_figs.py
python3 build_a3_html.py
python3 gen_a3_cover.py
```

### 一键重建 A4 产物

```bash
cd java-agent-series

python3 build_agent_code.py 04-RAG
python3 build_agent_md.py 04-RAG
python3 gen_a4_figs.py
python3 build_a4_html.py
python3 gen_a4_cover.py
```

### 一键重建 A5 产物

```bash
cd java-agent-series

python3 build_agent_code.py 05-规划与反思
python3 build_agent_md.py 05-规划与反思
python3 gen_a5_figs.py
python3 build_a5_html.py
python3 gen_a5_cover.py
```

### 一键重建 A6 产物

```bash
cd java-agent-series

python3 build_agent_code.py 06-工作流-vs-自主Agent
python3 build_agent_md.py 06-工作流-vs-自主Agent
python3 gen_a6_figs.py
python3 build_a6_html.py
python3 gen_a6_cover.py
```

### 一键重建 A7 产物

```bash
cd java-agent-series

python3 build_agent_code.py 07-多Agent
python3 build_agent_md.py 07-多Agent
python3 gen_a7_figs.py
python3 build_a7_html.py
python3 gen_a7_cover.py
```

### 一键重建 A8 产物

```bash
cd java-agent-series

python3 build_agent_code.py 08-评测
python3 build_agent_md.py 08-评测
python3 gen_a8_figs.py
python3 build_a8_html.py
python3 gen_a8_cover.py
```

### 一键重建 A9 产物

```bash
cd java-agent-series

python3 build_agent_code.py 09-安全
python3 build_agent_md.py 09-安全
python3 gen_a9_figs.py
python3 build_a9_html.py
python3 gen_a9_cover.py
```

### 一键重建 A10 产物

```bash
cd java-agent-series

python3 build_agent_code.py 10-稳定性
python3 build_agent_md.py 10-稳定性
python3 gen_a10_figs.py
python3 build_a10_html.py
python3 gen_a10_cover.py
```

### 一键重建 A11 产物

```bash
cd java-agent-series

python3 build_agent_code.py 11-框架选型
python3 build_agent_md.py 11-框架选型
python3 gen_a11_figs.py
python3 build_a11_html.py
python3 gen_a11_cover.py
```

### 一键重建 A12 产物

```bash
cd java-agent-series

python3 build_agent_code.py 12-CodingAgent
python3 build_agent_md.py 12-CodingAgent
python3 gen_a12_figs.py
python3 build_a12_html.py
python3 gen_a12_cover.py
```

### 一键重建 A13 产物

```bash
cd java-agent-series

python3 build_agent_code.py 13-Frontier
python3 build_agent_md.py 13-Frontier
python3 gen_a13_figs.py
python3 build_a13_html.py
python3 gen_a13_cover.py
```

### 一键重建 X1 产物

```bash
cd java-agent-series

python3 build_agent_code.py X1-MCPServer
python3 build_agent_md.py X1-MCPServer
python3 gen_x01_figs.py
python3 build_x01_html.py
python3 gen_x01_cover.py
```

### 一键重建 X2 产物

```bash
cd java-agent-series

python3 build_agent_code.py X2-JDK21
python3 build_agent_md.py X2-JDK21
python3 gen_x02_figs.py
python3 build_x02_html.py
python3 gen_x02_cover.py
```

### 重建系列索引页

```bash
cd java-agent-series
python3 build_index_html.py
# 输出 index.html（44.7 KB；校验文章 HTML/Markdown 与 demos 模块链接，无需联网）
```

> 索引页为单文件、无外部依赖；包含 4 阶段学习路线、15 篇文章卡片、核心/扩展/番外筛选、搜索（按 `/` 聚焦）及工程快速开始。文章增删或测试统计变化时，同步更新 `build_index_html.py` 顶部的 `ARTICLES`、`ROUTES`、统计与版本号后重建。

### 检查文章链接

```bash
cd java-agent-series
python3 check_links.py   # 离线：Markdown/HTML 本地链接、锚文本、图片与 NUL 占位符
```

- 每篇文章篇首「示例工程」提供对应模块的直链；第三节「最小可运行工程」打印完整 GitHub 地址（自动链接）：
  `https://github.com/kennethfan/java-agent-demos/tree/main/<module>`；
  使用共享核心的模块同时给出 `agent-core`；A11 另附 `a11-frameworks/labs`；X1 独立无核心链接。
- 外链（GitHub 仓库/模块、规范与基准站点、JEP、JDK 等）需联网核验；示例模块目录可通过 `gh api repos/kennethfan/java-agent-demos/contents/<module>?ref=main` 确认存在。
- 文章 HTML 由各 `build_a*_html.py`/`build_x0*_html.py` 生成；其中 `inline()` 的占位符替换需循环到稳定，否则 `[`00-系列总纲.md`](./00-系列总纲.md)` 这类“行内代码做链接文本”会残留 NUL（显示成 `0` 乱码）。

---

## 示例工程（demos）

环境：JDK 17（本地 17.0.7）、Maven 3.9+（本地 3.9.9）。

```bash
cd demos

# 离线跑全部单测（脚本化模型 + WireMock，不访问外网、不需要 Key）
mvn -q -o test

# 真实调用（需要 Key）
export LLM_API_KEY=sk-xxx
mvn -q -DskipTests -pl a01-minimal-agent -am package exec:java

# 自定义问题
mvn -q -DskipTests -pl a01-minimal-agent -am package exec:java \
  -Dexec.args="现在是几点？另外帮我算一下 17 + 25。"
```

环境变量：`LLM_API_KEY`（必填）、`LLM_BASE_URL`（默认 `https://api.deepseek.com`）、`LLM_MODEL`（默认 `deepseek-chat`）。详见 [demos/README.md](./demos/README.md)。

A2 示例运行：

```bash
cd demos
mvn -q -DskipTests -pl a02-tool-system -am package exec:java
```

A3 示例运行：

```bash
cd demos
mvn -q -DskipTests -pl a03-context-memory -am package exec:java
```

A4 示例运行：

```bash
cd demos
mvn -q -DskipTests -pl a04-rag -am package exec:java
```

A5 示例运行：

```bash
cd demos
mvn -q -DskipTests -pl a05-plan-reflect -am package exec:java
```

A6 示例运行：

```bash
cd demos

# 不需要 Key：只运行确定性路径（退出码 0）
mvn -q -DskipTests -pl a06-workflow -am package exec:java

# 配置 Key：额外运行 AI 摘要 + 人工审批暂停/恢复
LLM_API_KEY=sk-xxx mvn -q -DskipTests -pl a06-workflow -am package exec:java
```

A7 示例运行：

```bash
cd demos
LLM_API_KEY=sk-xxx mvn -q -DskipTests -pl a07-multi-agent -am package exec:java
```

A8 示例运行：

```bash
cd demos
LLM_API_KEY=sk-xxx mvn -q -DskipTests -pl a08-evals-observability -am package exec:java
```

A9 示例运行（无需 Key，确定性护栏演示）：

```bash
cd demos
mvn -q -DskipTests -pl a09-security -am package exec:java
```

A10 示例运行（无需 Key，离线可靠性演示；含本地回环 HTTP SSE）：

```bash
cd demos
mvn -q -DskipTests -pl a10-reliability -am package exec:java
```

A11 示例运行（离线版本矩阵内核，无需 Key）：

```bash
cd demos
mvn -q -DskipTests -pl a11-frameworks -am package exec:java
```

A11 框架实验室（独立工程，首次需联网；Embabel 需 JDK 21，详见 `demos/a11-frameworks/README.md`）：

```bash
cd demos/a11-frameworks/labs/spring-ai-lab && mvn -q test
# 其余 langchain4j-lab / openai-java-lab / adk-java-lab / langgraph4j-lab 同样在各自目录运行
# embabel-lab 需 JDK 21（本机 Corretto 21 已验证）
```

A12 示例运行（离线测试无需 Key；真实模型入口需 `LLM_API_KEY`，默认拒绝审批，`CODING_AGENT_AUTO_APPROVE=true` 仅演示）：

```bash
cd demos
mvn -q -o test
# 真实模型运行
LLM_API_KEY=sk-xxx CODING_AGENT_AUTO_APPROVE=true \
  mvn -q -DskipTests -pl a12-coding-agent -am package exec:java
```

A13 示例运行（离线演示，无需 Key、不访问网络）：

```bash
cd demos
mvn -q -o test
mvn -q -o -DskipTests -pl a13-frontier -am package exec:java
```

X1 示例运行（首次构建需联网下载 MCP Java SDK 2.2.1 与 Tomcat 11；之后可离线；本模块不依赖 `agent-core`）：

```bash
cd demos
mvn -q -o -pl x01-mcp-server test
# Streamable HTTP：默认 127.0.0.1:8080/mcp
mvn -q -o -DskipTests -pl x01-mcp-server -am package exec:java
# stdio 客户端启动脚本（MCP 客户端 command 指向绝对路径）
x01-mcp-server/run-stdio.sh
```

X2 示例运行（JDK 21，jenv 解析；`StructuredTaskScope` 在 21 中为 preview，需 `--enable-preview`；父 POM 仅 `[21,22)` profile 激活 X2）：

```bash
cd demos
export JAVA_HOME="$(JENV_VERSION=21.0.12.1 jenv javahome)"
mvn -q -o -pl x02-jdk21-concurrency -am test
mvn -q -o -DskipTests -pl x02-jdk21-concurrency -am package exec:exec
```

---

## A1 验收记录（2026-12-22）

- 测试：`mvn -q -o test` 共 11 个通过（agent-core 10 + a01 1）
- 加载验证：无 Key 时 `exec:java` 正确提示并退出，不发起网络请求
- 代码截图：26 张（一个代码块一张，原宽幅样式，不放大、不折行）
- 内容配图：3 张（560px 竖排 @2x）；封面：2 版（1880×800 / 1080×460）
- HTML：base64 = 0、`<pre>` = 0、29 张图片全部加载成功
- 390px 手机视口预览：内容配图正文约 13.1px，图片全部加载；代码截图保持原样未放大

## A2 验收记录（2026-12-22）

- 测试：`mvn -q -o test` 共 25 个通过（agent-core 21 + a01 1 + a02 3）
- 代码截图：17 张（一个代码块一张，原宽幅样式，不放大、不折行）
- 内容配图：3 张（560px 竖排 @2x）；封面：2 版（1880×800 / 1080×460）
- HTML：base64 = 0、`<pre>` = 0、20 张图片全部加载成功
- 390px 手机视口预览：20 张图片全部加载，无控制台错误
- 示例运行：无 Key 时 `exec:java` 正确提示并退出，不发起网络请求

## A3 验收记录（2026-12-22）

- 测试：`mvn -q -o test` 共 36 个通过（agent-core 31 + a01 1 + a02 3 + a03 1）
- 代码截图：19 张（一个代码块一张，原宽幅样式，不放大、不折行）
- 内容配图：3 张（560px 竖排 @2x）；封面：2 版（1880×800 / 1080×460）
- HTML：base64 = 0、`<pre>` = 0、22 张图片全部加载成功
- 390px 手机视口预览：22 张图片全部加载，无控制台错误
- 示例运行：无 Key 时 `exec:java` 正确提示并退出，不发起网络请求

## A4 验收记录（2026-12-22）

- 测试：`mvn -q -o test` 共 50 个通过（agent-core 43 + a01 1 + a02 3 + a03 1 + a04 2）
- 代码截图：19 张（一个代码块一张，原宽幅样式，不放大、不折行）
- 内容配图：3 张（560px 竖排 @2x）；封面：2 版（1880×800 / 1080×460）
- HTML：base64 = 0、`<pre>` = 0、22 张图片全部加载成功
- 390px 手机视口预览：22 张图片全部加载，无控制台错误
- 示例运行：无 Key 时 `exec:java` 正确提示并退出，不发起网络请求

## A5 验收记录（2026-12-22）

- 测试：`mvn -q -o test` 共 63 个通过（agent-core 55 + a01 1 + a02 3 + a03 1 + a04 2 + a05 1）
- 代码截图：20 张（一个代码块一张，原宽幅样式，不放大、不折行）
- 内容配图：3 张（560px 竖排 @2x）；封面：2 版（1880×800 / 1080×460）
- HTML：base64 = 0、`<pre>` = 0、23 张图片全部加载成功
- 390px 手机视口预览：23 张图片全部加载，无控制台错误
- 示例运行：无 Key 时 `exec:java` 正确提示并退出，不发起网络请求

## A6 验收记录（2026-12-22）

- 测试：`mvn -q -o test` 共 78 个通过（agent-core 64 + a01 1 + a02 3 + a03 1 + a04 2 + a05 1 + a06 6）
- 代码截图：19 张（一个代码块一张，原宽幅样式，不放大、不折行）
- 内容配图：3 张（560px 竖排 @2x）；封面：2 版（1880×800 / 1080×460）
- HTML：base64 = 0、`<pre>` = 0、22 张图片全部加载成功
- 390px 手机视口预览：22 张图片全部加载，无控制台错误
- 示例运行：无 Key 时仍运行确定性路径（自动通过 + 规则拒绝）并正常退出（退出码 0）；不发起模型请求；配置 Key 时才进入 AI 摘要 + 人工审批路径

## A7 验收记录（2026-12-22）

- 测试：`mvn -q -o test` 共 91 个通过（agent-core 76 + a01 1 + a02 3 + a03 1 + a04 2 + a05 1 + a06 6 + a07 1）
- 代码截图：21 张（一个代码块一张，原宽幅样式，不放大、不折行）
- 内容配图：3 张（560px 竖排 @2x）；封面：2 版（1880×800 / 1080×460）
- HTML：base64 = 0、`<pre>` = 0、24 张图片全部加载成功
- 390px 手机视口预览：24 张图片全部加载，无控制台错误
- 示例运行：无 Key 时提示缺少 `LLM_API_KEY` 并退出，不发起网络请求

## A8 验收记录（2026-12-22）

- 测试：`mvn -q -o test` 共 104 个通过（agent-core 84 + a01 1 + a02 3 + a03 1 + a04 2 + a05 1 + a06 6 + a07 1 + a08 5）
- 代码截图：28 张（一个代码块一张，原宽幅样式，不放大、不折行）
- 内容配图：3 张（560px 竖排 @2x）；封面：2 版（1880×800 / 1080×460）
- HTML：base64 = 0、`<pre>` = 0、31 张图片全部加载成功
- 390px 手机视口预览：31 张图片全部加载，无控制台错误
- 示例运行：无 Key 时提示缺少 `LLM_API_KEY` 并退出，不发起网络请求

## A9 验收记录（2026-12-22）

- 测试：`mvn -q -o test` 共 114 个通过（agent-core 92 + a01 1 + a02 3 + a03 1 + a04 2 + a05 1 + a06 6 + a07 1 + a08 5 + a09 2）
- 代码截图：25 张（一个代码块一张，原宽幅样式，不放大、不折行）
- 内容配图：3 张（560px 竖排 @2x）；封面：2 版（1880×800 / 1080×460）
- HTML：base64 = 0、`<pre>` = 0、28 张图片全部加载成功
- 390px 手机视口预览：28 张图片全部加载，无控制台错误
- 示例运行：无需 Key 运行 `a09-security` 正常退出（退出码 0），只跑确定性离线护栏演示，不发起网络请求

## A10 验收记录（2026-12-22）

- 测试：`mvn -q -o test` 共 133 个通过（agent-core 110 + a01 1 + a02 3 + a03 1 + a04 2 + a05 1 + a06 6 + a07 1 + a08 5 + a09 2 + a10 1）
- 代码截图：30 张（一个代码块一张，原宽幅样式，不放大、不折行）
- 内容配图：3 张（560px 竖排 @2x）；封面：2 版（1880×800 / 1080×460）
- HTML：base64 = 0、`<pre>` = 0、33 张图片全部加载成功
- 390px 手机视口预览：33 张图片全部加载，无控制台错误
- 示例运行：无需 Key 运行 `a10-reliability` 正常退出（退出码 0），离线演示（含本地回环 HTTP SSE），不访问外网

## A11 验收记录（2026-12-22）

- 版本快照（Maven Central 稳定版）：Spring AI 2.1.1、LangChain4j 1.25.0、openai-java 5.10.0、Google ADK 2.0.1、Embabel 1.5.5、LangGraph4j 1.9.15（2.0.0-beta3 为预发布未采用）
- 根聚合离线测试：`mvn -q -o test` 共 136 个通过（agent-core 110 + a01 1 + a02 3 + a03 1 + a04 2 + a05 1 + a06 6 + a07 1 + a08 5 + a09 2 + a10 1 + a11 3）
- 框架实验室（独立工程，首次在线解析依赖）：6 个各 1 个测试全部通过（5 个 JDK 17 lab；Embabel 1.5.5 需 JDK 21，已用 Corretto 21 单独验证），全量合计 142 个测试
- 代码截图：15 张（一个代码块一张，原宽幅样式，不放大、不折行）
- 内容配图：3 张（560px 竖排 @2x）；封面：2 版（1880×800 / 1080×460）
- HTML：base64 = 0、`<pre>` = 0、18 张图片全部加载成功
- 390px 手机视口预览：18 张图片全部加载，无控制台错误
- 示例运行：无需 Key 运行 `a11-frameworks` 正常退出（退出码 0），不访问外网

## A12 验收记录（2026-12-22）

- 测试：根聚合 `mvn -q -o test` 共 **149** 个通过（agent-core 110 + a01 1 + a02 3 + a03 1 + a04 2 + a05 1 + a06 6 + a07 1 + a08 5 + a09 2 + a10 1 + a11 3 + a12 13）；A11 六个框架实验室 6 个测试单独通过，全量合计 155 个
- A12 新增 13 个离线测试：路径/搜索/文件/补丁事务/补丁工具/命令/Git/RepoMap/脚本模型端到端（审批通过与拒绝）/A8 `EvalHarness` 轨迹+工作区验收
- 代码截图：16 张（一个代码块一张，原宽幅样式，不放大、不折行）
- 内容配图：3 张（560px 竖排 @2x）；封面：2 版（1880×800 / 1080×460）
- HTML：base64 = 0、`<pre>` = 0、19 张图片全部加载成功
- 390px 手机视口预览：19 张图片全部加载，无控制台错误
- 示例运行：无 Key 运行 `a12-coding-agent` 打印用法并以退出码 1 结束；未调用真实模型，不访问外网

## A13 验收记录（2026-12-22）

- 测试：根聚合 `mvn -q -o test` 共 **160** 个通过（agent-core 110 + a01 1 + a02 3 + a03 1 + a04 2 + a05 1 + a06 6 + a07 1 + a08 5 + a09 2 + a10 1 + a11 3 + a12 13 + a13 11）；A11 六个框架实验室 6 个测试单独通过，全量合计 166 个
- A13 新增 11 个离线测试：MCP 形状/错误分层/通知、A2A 状态机与 input-required、AG-UI SSE/回放、多模态 content parts、Computer Use 坐标与动作校验、基准卡片与 pass@k、离线 Main
- 代码截图：12 张（一个代码块一张，原宽幅样式，不放大、不折行）
- 内容配图：3 张（560px 竖排 @2x）；封面：2 版（1880×800 / 1080×460）
- HTML：`<pre>` = 0、无内嵌 data URI 图片（`<img src="data:...">` = 0）、15 张图片全部加载成功；正文/代码示例中仅出现协议字符串 `data:image/png;base64,...`，非内嵌资源
- 390px 手机视口预览：15 张图片全部加载，无控制台错误
- 示例运行：无需 Key 运行 `a13-frontier` 离线演示正常退出（退出码 0），不访问外网

## X1 验收记录（2026-12-22）

- 版本：MCP Java SDK 2.2.1（`mcp-core` + `mcp-json-jackson3`；Jackson 3.1.9、`jackson-annotations:2.21`）；Tomcat 11.0.30；Jakarta Servlet 6.1；JDK 17（jenv 当前 17.0.7）
- 测试：根聚合 `mvn -q -o test` 共 **166** 个通过（A13 的 160 + x01 6）；A11 六个框架实验室 6 个测试单独通过，全量合计 172 个
- X1 新增 6 个测试：本地工具服务 2、Host/Origin 校验 1、真实 SDK Streamable HTTP 客户端 2（initialize/listTools/callTool/工具错误/跨站 Origin 403 与本机 Origin 200）、真实 SDK stdio 子进程客户端 1
- 代码截图：9 张（一个代码块一张，原宽幅样式，不放大、不折行）
- 内容配图：3 张（560px 竖排 @2x）；封面：2 版（1880×800 / 1080×460）
- HTML：base64 = 0、`<pre>` = 0、12 张图片全部加载成功
- 390px 手机视口预览：12 张图片全部加载，无控制台错误
- 入口验证：`--help` 退出码 0；`run-stdio.sh` 冒烟首行 stdout 为合法 JSON-RPC initialize 响应（Maven/日志均导向 stderr）；无模型调用、无外网请求（仅本机回环与本地子进程）

## X2 验收记录（2026-12-22）

- JDK 21：jenv 解析 `21.0.12.1`（Corretto 21.0.12.1），命令 `JAVA_HOME="$(JENV_VERSION=21.0.12.1 jenv javahome)"`；默认 JDK 17 主线不变
- 测试：X2 单模块 `mvn -q -o -pl x02-jdk21-concurrency -am test` **9 个通过**；JDK 17 根聚合 `mvn -q -o test` **166 个通过**（X2 不激活）；JDK 21 根聚合 `mvn -q -o test` **175 个通过**（166 + X2 9）；A11 框架实验室 6 个测试单独通过，合计 181 个
- X2 新增 9 个测试：虚拟线程工具批次 4（屏障并发/虚拟线程/保序、Semaphore 并发峰值 2、250ms 超时中断、写操作整批串行）+ 结构化扇出 4（ShutdownOnFailure 并发有序、失败取消兄弟、ShutdownOnSuccess 竞速取消慢来源、超时取消全部）+ Main 输出 1
- `exec:exec` 离线演示退出码 0：实测 sequential≈517ms / virtual≈138ms、orderPreserved=true、structured-all、first-success=fast-source（耗时仅作展示，测试断言并发语义不写耗时比值）
- 代码截图：8 张（一个代码块一张，原宽幅样式，不放大、不折行）
- 内容配图：3 张（560px 竖排 @2x）；封面：2 版（1880×800 / 1080×460）
- HTML：base64 = 0、`<pre>` = 0、11 张图片全部加载成功
- 390px 手机视口预览：11 张图片全部加载，无控制台错误
- 边界：虚拟线程为 JDK 21 正式特性；`StructuredTaskScope` 在 JDK 21 为 preview（编译/测试/运行带 `--enable-preview`）；父 POM `jdk21-preview` profile 仅在 JDK `[21,22)` 激活；未调用模型、未访问外网

---

## 已知坑位

| 坑 | 现象 | 解法 |
|---|---|---|
| **离线 Maven 报仓库来源不符** | `mvn -o` 提示 artifact 已缓存但来自其它仓库 ID | 首次联网 `mvn test` 拉取/校验一次，或确保所用插件版本已由当前镜像缓存（本项目插件版本见父 POM） |
| **`mvn -pl a01-minimal-agent exec:java` 找不到 agent-core** | `agent-core` 未安装到本地仓库 | 加 `-am` 连同 `agent-core` 一起构建：`-pl a01-minimal-agent -am` |
| **父 POM 跳过 exec:java** | 在父/核心模块报 `mainClass` 缺失 | 父 POM 已配置 `<skip>true</skip>` 与占位 `mainClass`；篇目模块覆盖 `<skip>false</skip>` 和真实入口类 |
| **中文路径渲染 SVG 失败** | Chrome 打开中文路径容易 `ERR_FILE_NOT_FOUND` | `gen_a*_figs.py` 先把 SVG 复制到 `/tmp/agent-figs-build`（A2 为 `/tmp/agent-a2-figs-build`）再渲染 |
| **封面中文方块** | Menlo 渲染中文变成 □□ | 中文行统一用 PingFang / STHeiti；纯 ASCII 行才用 Menlo |
| **截图覆盖** | 补写章节后重跑导致 `code-1.png` 被新内容替换 | 只改 `.src.md`，用 `build_agent_code.py` 全量重建（先清旧图再编号） |
| **源码含连续三个反引号** | `build_agent_code.py` 的代码块正则会提前闭合，截图张数与编号错乱 | 文章内嵌的源码里避免直接出现三反引号字面量（如 `JsonReplies` 用 FENCE 常量拼接）；或把解析改为行首围栏判定 |
| **手机端内容配图看不清** | 旧版 1080px 三栏配图在 343px 宽度下缩到 5–6px | 内容配图改 560px 竖排单栏、正文字号 ≥ 18px；代码截图按用户要求不放大，保持原宽幅 |
| **正文示例里的 base64 文本** | A13 讲解多模态协议时正文出现 `data:image/png;base64,...`，简单全文搜索 `base64` 会误报内嵌资源 | 校验应检查 `<img src="data:`/data URI 标签（或 `data:image` 仅出现在正文 code 文本）；A13 验收按内嵌图片 = 0 记录 |
| **Jackson 3 报 `JsonSerializeAs` 缺失** | MCP Java SDK 2.2.1 的 Jackson 3 需要 `jackson-annotations:2.21`，与旧 Jackson 2（如 agent-core 的 2.19.2）同 classpath 时可能解析到旧版并 `NoClassDefFoundError` | X1 独立于 `agent-core`；已有项目显式对齐 `jackson-annotations:2.21`（或评估 SDK 的 `mcp-json-jackson2` 绑定），并用 `mvn dependency:tree` 验证 |
| **stdio 的 stdout 被污染** | Maven 输出、启动 banner、Logback 默认 ConsoleAppender 写 stdout 会让 MCP 客户端 JSON 解析失败 | 包装脚本把构建输出重定向到 stderr 再 `exec java`；日志实现显式写 stderr；测试检查首行 JSON |
| **图配文太长被裁切** | X1 首版 fig2/fig3 描述超过 560px 画布右边界 | 渲染后必须 `read_image` 检查；描述控制在约 30 个汉字/行内，或拆成两行；X1 已修正并重渲染 |
| **X2 preview API 全链路参数** | JDK 21 的 `StructuredTaskScope` 是 preview，仅编译加参数运行仍报错；`exec:java` 在 Maven JVM 内无法临时加 preview 参数 | 编译器与 surefire 都加 `--enable-preview`；Main 用 `exec:exec` fork 新 JVM；父 POM profile 仅 `[21,22)` 激活 X2；用 jenv 解析 `JAVA_HOME` |
| **`exec:exec` 的 classpath 与父模块校验** | 参数里写 `%classpath` 导致找不到 Main；聚合父 POM 也会因缺 `executable` 报错（即使 skip=true 也先校验） | 模块用 `<classpath/>` 元素；父 POM exec 插件配置占位 `<executable>${java.home}/bin/java</executable>`，子模块用 `<skip>false</skip>` 覆盖 |
| **JDK 21 多个 preview 陷阱** | 把 X2 放进 JDK 17/25 根构建失败；`ExecutorService.close()` 等待忽略中断任务；`synchronized` 内阻塞会 pin 载体线程 | Maven profile 按 JDK 范围隔离；测试/工具使用可中断阻塞与闩锁；阻塞路径用 `ReentrantLock`/缩小同步区；虚拟线程用 Semaphore 限流、CPU 任务留给平台池 |
| **X2 封面标题重叠** | 封面用 `ImageDraw.text` 的 y 是顶部而非基线，大标题下沿压住副标题 | 生成后 `read_image` 复查；X2 调整标题/副标题坐标并重新生成 |
| **索引页与文章/统计脱节** | 新增文章或测试数变化后，索引页缺卡片/数字过期 | `build_index_html.py` 的 `ARTICLES/ROUTES` 与统计为单一数据源；构建时逐项校验 HTML/Markdown 与 demos 模块存在；改完重建 |
| **行内代码作链接文本的 NUL 乱码** | 15 篇 HTML 末尾 `系列总纲：` 锚文本显示为 `0`，源 Markdown 正常 | `[`00-系列总纲.md`](./00-系列总纲.md)` 先转成行内代码占位符再被链接正则嵌套；`build_*_html.py` 的 `inline()` 改为循环替换直到无占位符，全部 HTML 重建；`check_links.py` 检查 NUL 与空锚文本 |
| **裸 URL 自动链接 `IndexError: no such group`** | `keep_url` 使用 `m.group(1)`，但 URL 正则没有捕获组；只有新增裸仓库地址后触发 | 改为 `m.group(0)`；给 URL 自动链接加 `word-break:break-all` 防手机溢出；重建 15 篇并跑 `check_links.py` 与 390px 浏览器检查 |
| **文章源码链接只到根仓库/指向错误模块** | 读者需自行找模块；A11 的 labs、A13/X1 模块链接不直观 | 所有文章篇首 + 第三节加 `<module>` 直链；使用 agent-core 的补核心链接，A11 补 `labs/`；用 gh API 逐模块验证目录存在 |
