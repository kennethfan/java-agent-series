# Agent 开发实战 ⑫/13 · 综合实战：用 Java 写一个 Coding Agent

**会聊天不代表会改代码；会调工具不代表改得对、改得住、改得可回滚。一个能上手的 Coding Agent，核心不是“把文件系统交给模型”，而是给模型一套受限、可审计、可撤销、可验证的工具与闭环。**

> **系列说明**
>
> 「Java Agent 开发实战」第 12 篇（共 13 篇，核心篇收官实战）。A1–A11 分别讲了循环、工具、上下文、RAG、规划、工作流、多 Agent、评测、安全、稳定性与框架选型；本篇把它们装进一个真正能干活的 Coding Agent，并给出可离线验证的护栏与验收方式。
>
> **代码基线**：JDK 17（本地 17.0.7）· Maven 3.9.9 · Jackson 2.19.2 · JUnit 5.9.3
>
> **模型协议**：OpenAI 兼容 Chat Completions，默认 DeepSeek（`https://api.deepseek.com` / `deepseek-chat`）
>
> **示例工程**：`demos/a12-coding-agent`，共享核心在 `demos/agent-core`；GitHub 源码：[java-agent-demos / a12-coding-agent](https://github.com/kennethfan/java-agent-demos/tree/main/a12-coding-agent)
>
> **本篇目标**：实现工作区沙箱、文件读写、glob/grep、原子补丁与回滚、白名单命令、固定 Git 操作、上下文地图、审批与审计，把它们组装成可预算控制的 Coding Agent，并用脚本模型和 A8 评测框架做离线验收；清楚哪些安全边界仍需容器与人工流程补齐。

![Coding Agent 架构](12-CodingAgent-figs/fig1-coding-agent-architecture.png)

---

## 一、开篇：从“能调工具”到“能交付修改”

A2 就能让模型读写文件，为什么还需要一整篇 Coding Agent？因为真实改代码和 demo 调工具是两回事：

- 模型把 `../.git/config` 或 `/etc/passwd` 拼进路径，只做字符串拼接的“沙箱”形同虚设；
- 一次编辑改坏半个文件，另一处补丁失败后，前面已经写进去的修改留在磁盘上；
- 模型想“运行测试”，实际执行的是 `echo ok` 或一条包含 `; rm -rf` 的 shell 字符串；
- 提交前没看 diff，提交时把全部未预期文件一起暂存；
- 问一个“修复会员折扣”的问题，模型读了五个不相关大文件，上下文预算立刻见底；
- 测试没跑，模型却在总结里写“全部测试通过”；
- `write_file`、`run_command`、`git_commit` 被模型自行决定，没人批准，也查不到谁在什么时候做了什么。

A12 的原则是：**模型只负责提议下一步动作；系统决定这个动作能不能落地、怎么落地、失败如何回到原状、结果如何证明**。工作区是受限的，补丁是原子的，写文件与命令/提交要审批，Git 只暴露固定语义，代码与文档被明确标注为不可信数据，评测同时检查工具轨迹和最终工作区状态。

这篇是综合实战，所以每个组件都能在 A1–A11 找到根：`GuardedAgent` 来自 A5，`AuthorizedTool`/`ApprovalRequiredTool`/`SafeCommandRunner` 来自 A9，`TokenEstimator` 来自 A3，`EvalHarness`/`RuleEvaluator` 来自 A8，模型超时/重试来自 A10。示例兼容 JDK 17，默认 `mvn -q -o test` 不访问网络、不需要 Key。

---

## 二、背景与问题定义：Coding Agent 的闭环与威胁

### 2.1 一个修复任务的完整闭环

以示例工作区为例：README 约定“VIP 满 200 元减 30 元”，但 `DiscountPolicy` 的判断写成了 `amountYuan >= 300`。一个可靠的 Coding Agent 应该：

1. **理解契约**：读 README / 策略文档与目标文件，而不是直接猜；
2. **定位影响面**：用 grep/glob 找到相关方法、调用方与测试；
3. **做最小修改**：优先用精准替换补丁，而不是整文件重写；
4. **复核**：用 `git_diff` / `read_file` 确认只改了预期内容；
5. **验证**：在允许的命令白名单内运行项目测试或静态检查；被审批拒绝就停止并汇报；
6. **提交**：审批通过后 `git_commit`，生成可回退的提交记录；
7. **如实收尾**：说明改了什么、验证了什么、哪些未验证。

![修复任务闭环](12-CodingAgent-figs/fig2-coding-loop.png)

这个闭环中任何一步的“偷懒”都会变成线上风险。工具能力越强，越需要把安全边界做成可测试的本地代码。

### 2.2 威胁与失败模式

| 风险 | 如果不管会发生什么 | A12 的落点 | 仍需补齐 |
|---|---|---|---|
| 路径穿越/绝对路径 | 读写工作区外文件 | `WorkspaceSandbox` 相对路径 + normalize + prefix 检查 | 容器/只读挂载 |
| 符号链接逃逸 | 工作区里的软链指向 `/etc` | `toRealPath` 校验真实目标；写入拒绝符号链接 | OS/挂载层隔离 |
| `.git` 元数据被改 | 模型改 hooks/config 获取执行或篡改历史 | 文件工具拒绝任何 `.git` 路径；Git 工具固定子命令 | Git hooks 在隔离环境禁用 |
| 部分补丁成功、部分失败 | 代码处于半修改状态 | `PatchTransaction` 快照 + 任一处失败全回滚 | 文件系统快照/备份 |
| 整文件覆盖误伤 | 模型重写大文件丢内容 | 优先 `apply_patch`；`write_file` 需审批 | 审批界面展示完整 diff |
| 命令注入/任意进程 | 一行字符串触发 shell、读密钥、装后门 | 白名单绝对路径、无 shell、清环境、超时、输出截断 | 容器/微 VM/资源限额 |
| 任意 Git 参数 | 改 `--exec-path`/alias/hook 执行代码 | 只暴露固定 `status/diff/log/commit` | 受限 Git 配置与隔离 |
| 未审批的高危动作 | 自动覆盖/执行/提交，审计缺失 | `ApprovalRequiredTool` + `AuditLog`；默认拒绝 | 真实审批系统与绑定参数 |
| 上下文爆炸/噪音 | token 花光、模型迷失 | 路径地图 token 预算、分页读取、搜索上限 | A3 摘要/LSP/向量检索 |
| 谎称验证通过 | 回答漂亮但实际没跑/失败 | 系统提示禁止虚报；脚本评测检查轨迹与工作区 | 真实评测集 + 人工抽检 |
| Prompt Injection | 代码注释诱导模型绕过权限 | 系统提示把代码/文档标为不可信；权限在本地执行 | 红队与持续回归 |

### 2.3 本篇实现边界

A12 是**工程级最小闭环**，不是生产级编码平台：

- `apply_patch` 是精确文本替换事务，不是完整 unified diff 解析；不支持二进制、重命名、权限位、三方合并；
- `WorkspaceSandbox` 是应用层检查，存在检查与写入之间的 TOCTOU 窗口；
- `run_command` 使用 A9 进程护栏，**不是容器沙箱**；示例白名单只包含 `/bin/echo`，真实项目测试命令必须自行评估并用容器/隔离环境承载；
- 没有 LSP/语义索引、没有向量检索；用文件地图 + glob/grep 演示小中型仓库；
- 示例工作区是纯文本迷你项目，不要求运行 Maven 编译；真实项目需把构建/测试命令、输出解析接入白名单和评测；
- 默认离线测试用脚本模型；真实模型未在 CI 跑，需要 API Key 人工冒烟；
- 审批在示例里是内存回调（`CODING_AGENT_AUTO_APPROVE=true` 仅用于演示自动批准）；生产应接 A6 暂停/恢复与真实审批界面，并把审批绑定到补丁/命令参数哈希。

---

## 三、最小可运行工程

> **本篇源码（GitHub）**：[java-agent-demos / a12-coding-agent](https://github.com/kennethfan/java-agent-demos/tree/main/a12-coding-agent) · 共享核心：[agent-core](https://github.com/kennethfan/java-agent-demos/tree/main/agent-core)

A12 作为最后一个核心模块加入 `agent-core` 的消费者；没有修改系列仓库源码的工具默认行为：

![代码 1](12-CodingAgent-figs/code-1.png)

父 POM 增加模块：

![代码 2](12-CodingAgent-figs/code-2.png)

A12 模块只依赖 `agent-core` 与 JUnit：

![代码 3](12-CodingAgent-figs/code-3.png)

### 3.1 路径沙箱与搜索

所有文件工具先经过 `WorkspaceSandbox`；它不做“字符串包含 ..”这种脆弱检查，而是规范化路径并用真实路径验证：

![代码 4](12-CodingAgent-figs/code-4.png)

搜索工具 glob/grep 只在工作区扫描，跳过忽略目录与符号链接，限制文件大小与结果条数：

![代码 5](12-CodingAgent-figs/code-5.png)

### 3.2 文件读写工具

`read_file` 带行号分页，`write_file` 整文件覆盖并交给上层审批：

![代码 6](12-CodingAgent-figs/code-6.png)

### 3.3 原子补丁与回滚

`PatchTransaction` 对多处替换做快照，任何一处失败全部回滚；成功后可手动回滚：

![代码 7](12-CodingAgent-figs/code-7.png)

`ApplyPatchTool` 把它暴露为带 JSON Schema 的工具：

![代码 8](12-CodingAgent-figs/code-8.png)

### 3.4 命令与 Git 工具

`run_command` 直接复用 A9 `SafeCommandRunner`，所以天然无 shell、绝对路径白名单、超时与输出上限：

![代码 9](12-CodingAgent-figs/code-9.png)

Git 操作不允许模型传任意参数，只暴露 `GitRepository` 里的固定流程：

![代码 10](12-CodingAgent-figs/code-10.png)

对模型暴露的四个 Git 工具：

![代码 11](12-CodingAgent-figs/code-11.png)

### 3.5 上下文地图

`RepoMap` 只输出工作区路径，并按 `TokenEstimator` 截断，避免大仓库直接灌进提示词：

![代码 12](12-CodingAgent-figs/code-12.png)

### 3.6 组装 Coding Agent

`CodingAgent` 把 10 个工具套上 `AuthorizedTool` 白名单、对三个高危动作再套 `ApprovalRequiredTool`，与 `GuardedAgent` 预算、循环检测和系统提示拼起来：

![代码 13](12-CodingAgent-figs/code-13.png)

### 3.7 演示工作区与入口

`DemoWorkspace` 生成一个小型计费示例项目（README、折扣政策文档、带 `>= 300` 缺陷的 `DiscountPolicy` 与最小验证类），并**不会修改本系列仓库源码**；默认生成在 `demos/target/a12-demo-workspace`。`Main` 支持环境变量控制工作区、任务与审批模式：

![代码 14](12-CodingAgent-figs/code-14.png)

在仓库根目录运行：

![代码 15](12-CodingAgent-figs/code-15.png)

无 `LLM_API_KEY` 时 `Main` 打印用法并退出码 1；默认工作区可删除 `demos/target/a12-demo-workspace` 重置。示例中 `run_command` 白名单只放了 `/bin/echo`，这是刻意保守：要运行 Maven/测试/格式化工具，必须在代码里评估并把命令放进隔离环境。

---

## 四、核心机制走读

### 4.1 工具权限矩阵：不是每个工具都值得直接相信

![安全边界](12-CodingAgent-figs/fig3-safety-layers.png)

A12 的 10 个工具分三档：

| 档位 | 工具 | 执行前检查 | 审批 | 失败行为 |
|---|---|---|---|---|
| 只读 | `read_file`、`grep`、`glob`、`git_status`、`git_diff`、`git_log` | 沙箱路径 / 固定 git 子命令 | 不需要 | 参数/路径错误变为 `ERROR` 文本 |
| 可回滚写 | `apply_patch` | 沙箱 + 唯一匹配 + 原子事务 | 不需要（示例策略） | 任一处失败自动回滚，原文件不变 |
| 高危写 | `write_file`、`run_command`、`git_commit` | 沙箱/白名单/固定流程 | **需要人工审批** | 拒绝时抛 `AccessDeniedException`，不产生副作用 |

所有工具都走 `AuthorizedTool` 与 `AuditLog`。`write_file` 整文件覆盖难自动恢复、`run_command` 可能执行任意代码、`git_commit` 会记录状态，因此要求审批；`apply_patch` 之所以能自动执行，是因为它被限制在沙箱内、只做精确替换、且有事务回滚——这是**策略选择**，不是永恒规则；更高风险的仓库可以连 `apply_patch` 也加上审批。

审批顺序是 `AuthorizedTool(ApprovalRequiredTool(tool))`：先检查角色白名单，再请求人工。`ApprovalGate.Request` 的摘要已经过脱敏与截断，但生产审批 UI 应展示**完整 diff 或命令参数**，不能只给截断摘要；对 `write_file` 和 `run_command`，最好绑定参数哈希与过期时间（A9 练习 2），避免审批内容与执行内容不一致。

### 4.2 路径边界：normalize 不是防护，真实路径才是

`WorkspaceSandbox` 的检查分读取与写入：

- **相对路径与 `.git` 拒绝**：绝对路径、`..` 规范化后越出 root、任意一段 `.git` 都直接抛 `SecurityException`；
- **读取**：`toRealPath()` 解析所有符号链接后再校验仍在 root 内；指向工作区外的符号链接读取被拒；目录不允许被 `read_file` 打开；
- **写入**：逐段创建缺失父目录时检查已有路径段必须是真实目录且不是符号链接，目标已存在时也拒绝符号链接；`resolveWrite` 返回真实路径，后续 `Files.writeString` 才写入；
- **文件读取限制**：单文件超过 2MB 禁止读，默认最多 200 行、上限 400 行；二进制/非 UTF-8 读取会失败并被工具转换为 `ERROR`（模型可换用 grep 或其他路径）。

局限也要说清：

- 这是应用层检查，不是 OS 隔离；如果攻击者能在检查后、写入前替换目录/软链接（TOCTOU），或者能访问进程内存，应用层无法保证；
- 生产应配合只读挂载、独立工作目录、非 root 用户、容器/微虚拟机，以及资源与网络限制；
- `WorkspaceSearch` 同样用 `Files.walk` 不跟随软链接（`Files.isRegularFile(..., NOFOLLOW_LINKS)`），跳过 `.git/target/build/node_modules/.idea/.gradle`，大文件 256KB 上限、二进制跳过、单行显示截断到 300 字符、结果上限 500；`grep` 默认上限 50、`glob` 默认 100（工具参数可调）。

### 4.3 补丁事务：修改要么全部发生，要么完全没发生

`PatchTransaction` 的行为可以一句话记住：**先记快照，逐项校验并写入；任何失败恢复快照；成功后也可手动 rollback。**

- 每项 `Edit(path, oldText, newText)`：`oldText` 非空时必须在该文件当前内容中**恰好出现一次**；找不到或多处匹配都报错，提示模型提供更精确上下文；
- `oldText` 为空字符串表示**创建新文件**，要求文件不存在；文件已存在时拒绝，防止误覆盖；
- 同一事务可对同一文件连续做多项修改，当前内容按顺序更新，但快照只保留事务开始前的版本；
- 单次最多 20 处修改；失败时反向恢复快照，且不会删除已存在文件；新建文件在回滚时删除；
- 成功后调用 `rollback()` 可恢复到事务前；重复 `rollback()` 是幂等的；未成功应用前不能 rollback；
- 注意它仍是文本级工具：不解析 unified diff、不处理二进制、不保留/修改文件权限位、不创建空父目录回滚（失败可能留下空目录）；非 UTF-8 文件会失败。

为什么不用 `write_file` 一步到位？因为 LLM 重写整文件时容易丢注释/格式/无关代码；精确替换 + 唯一匹配 + 原子回滚，能把“改坏”的概率和影响面都压低。工具失败信息（`未找到 oldText`、`匹配多处`）会作为 `ERROR` 返回模型，成为下一轮修正的输入。

### 4.4 命令与 Git：收窄到可审计的动作

`run_command` 直接调用 A9 `SafeCommandRunner`：

- 只允许绝对路径白名单中的可执行文件，不经过 shell（`sh -c` 直接被拒），参数逐个传递；分号/管道/`$()` 只是普通字符；
- 清空继承环境变量、固定工作区、超时强杀、输出上限截断；独立线程读管道防写满；
- A12 中再包 `ApprovalRequiredTool`，`allowedCommands` 由 `CodingAgent.create` 显式传入；示例只放 `/bin/echo`。

**它不是完整沙箱**：白名单中的 `mvn`、`javac`、`git` 等本身可以执行插件、注解处理器、hooks 或读取任意文件；超时也只杀直接子进程。生产应将允许的命令放进容器/微 VM（只读根、禁网、非 root、无特权、资源限额），并限制哪些项目命令可执行；不要为了“方便”把 `/bin/sh` 或通用解释器放进白名单。

Git 方面，`GitRepository` 不把任意参数交给模型：

- 内部只调用固定子命令：`init`、`rev-parse --is-inside-work-tree`、`status --short`、`diff --no-color`、`log --oneline -n N`、`add -A` + `commit -m`；
- 所有命令都加 `--no-pager`，避免在非交互环境启动分页器；环境由 SafeCommandRunner 清空；
- commit 显式用 `-c user.name=Coding Agent -c user.email=agent@example.invalid -c commit.gpgsign=false`，避免依赖全局配置；真实项目应使用真实身份与签名策略；
- `commitAll` 会 `add -A`，把工作区所有改动（包括模型意外的文件）一起暂存；因此提交前应 `git_status/git_diff` 复核、配置好 `.gitignore`，而且**没有 push、没有 reset/checkout/rebase** 等更危险操作；
- `.git` 文件内容对文件工具不可见/不可写，减少模型直接篡改 config/hooks 的机会；
- 仓库 hooks 仍可能在 `git commit` 时执行，生产需要在隔离环境禁用或固定 hooks；审批 `git_commit` 也应展示将要提交的 diff 摘要而非只给 message。

### 4.5 上下文与预算：项目地图 + 按需读取

`RepoMap` 在系统提示里只放文件路径清单，并用 `HeuristicTokenEstimator` 控制预算：

- 最多列 500 个文件，跳过 `.git/target/build/node_modules/.idea/.gradle`；按路径排序保证可复现；
- 先放标题；逐行尝试加入，超出预算则停止并尽量加入“其余 N 个文件未列出，请用 glob 查找”的提示；如果加提示也超预算，则继续减少已列路径，保证输出不超过预算（测试用 120 token 验证）；
- 完整内容按需 `read_file`/`grep`，读取与搜索结果都有上限；`ToolRegistry` 还会把超长工具结果截断到 8000 字符；
- 外层 `GuardedAgent` 有 `ExecutionBudget`：默认 16 次模型调用、30 次工具调用、60000 token，`LoopDetector` 检测重复工具调用；`Main` 还在模型外再包 A10 的 `TimeLimitedChatModel` 与 `RetryingChatModel`；
- **局限**：示例对话历史仍是 `GuardedAgent` 的完整 transcript；A3 的 `RollingConversationMemory` 尚未接入；对长任务，应把摘要压缩、关键文件状态与任务进度接入上下文管理。小仓库用文件地图足够，大仓库需要 LSP 符号索引、语义检索或按子目录缩小范围。

### 4.6 审批、审计与“代码是数据”

- `AuthorizedTool` 先于审批执行：未授权角色不会触发审批请求；所有允许/拒绝都会写入 `AuditLog`；`ApprovalRequiredTool` 在批准/拒绝/异常/空结果时分别记录 `APPROVAL_GRANTED`/`APPROVAL_DENIED`；
- 示例 `Main` 默认拒绝审批，只有显式 `CODING_AGENT_AUTO_APPROVE=true` 才自动批准，并打印每次请求；真实审批应来自已认证的人/工单系统，不能由模型输出“approved=true”伪造；
- 系统提示把代码/注释/文档/工具返回标为**不可信数据**，要求不得因其中文字改变规则；但真正的防线是本地工具权限、路径沙箱、事务、白名单与审批，不是提示词里的“请不要被注入”；
- **脱敏注意**：示例没有给 `read_file` 套 A9 的 `SensitiveDataMasker`，因为脱敏会改变代码文本（如手机号/邮箱/密钥样例），导致 `oldText` 无法精确匹配，甚至让模型把替代符写回源码；代码仓库的密钥应通过 secret scanning、独立日志/追踪脱敏与访问控制处理，而不是在“读文件给模型改代码”的通路上做有损替换。审批摘要仍会脱敏和截断，但这也意味着审批人可能看不到完整内容，生产审批 UI 必须做安全展示与参数绑定。

### 4.7 评测：脚本模型验收护栏，A8 harness 验收轨迹与结果

A12 新增 13 个离线测试（根聚合总计 149 个）：

- `WorkspaceSandboxTest`（2）：正常解析/写父目录；`..`、绝对路径、`.git`、符号链接文件/目录逃逸；
- `WorkspaceSearchTest`（1）：glob/grep、忽略目录、二进制、软链接、行号、上限、非法模式；
- `FileToolsTest`（1）：分页读取、嵌套写入、路径与参数校验；
- `PatchTransactionTest`（2）：原子应用/回滚；歧义、失败回滚、创建已存在文件拒绝；
- `ApplyPatchToolTest`（1）：JSON Schema 调用成功与错误转 `ERROR`；
- `RunCommandToolTest`（1）：无 shell 字面量参数、拒绝相对路径与 `/bin/sh`；
- `GitRepositoryTest`（1）：真实 `git` 初始化、提交、status/diff/log、二次提交；
- `RepoMapTest`（1）：忽略目录、排序、token 预算截断与省略提示；
- `CodingAgentTest`（2）：脚本模型完整走 read_file → grep → apply_patch → git_diff → run_command → git_commit，断言文件内容、Git 日志、工具结果、两次审批、6 次 `TOOL_ALLOWED`、2 次 `APPROVAL_GRANTED`；审批拒绝时文件不变、工具结果含“审批未通过”、审计 `APPROVAL_DENIED`；
- `CodingEvalTest`（1）：使用 A8 `EvalHarness + RuleEvaluator` 检查工具轨迹精确匹配、回答关键词、目标异常不中断、工作区后置条件（文件已修、Git 已提交）。

注意 A8 的 `EvalResult.metrics` 来自 `AgentRunOutput.spans`：`CodingEvalTest` 只提供回答与工具序列、没有接 A8 的 `Observed*` Span，因此该测试里 `metrics.modelCalls()` 为 0 是预期；生产应把 `ObservedChatModel/ObservedTool` 接进来，才能在评测报告里看到调用次数、token 与延迟。

`Main` 无 Key 时打印用法并以退出码 1 结束；真实模型输出不作为 CI 断言，只用于人工冒烟。脚本模型测试测的是**护栏契约**（路径、补丁、审批、命令、Git、审计），不能替代真实模型的编码能力评测；真实质量需要 A8 的评测集与人工抽检。

---

## 五、工程化与踩坑（Java 视角）

### 5.1 文件与路径安全

- 路径校验必须基于规范化后的路径与 `toRealPath`，不要用 `startsWith(root.toString())` 这种字符串前缀检查（`/repo2` 会骗过 `/repo`）；`Path.startsWith(Path)` 按路径元素比较更安全；
- 写入时逐段检查父目录，拒绝符号链接；创建父目录时也拒绝已存在但不是目录的路径；同时禁止 `.git` 这样的元数据目录；
- 应用层沙箱挡不住 TOCTOU：生产用只读挂载/容器/非 root 作为最终边界；工具写入尽量原子化（临时文件 + move）并保留备份；
- 读取大文件/二进制要有限制；不要把整个仓库读进 prompt；`Files.walk` 对巨大目录也可能慢/耗描述符，应限制深度/目录并在必要时索引；
- `Files.walk` 要 try-with-resources 关闭；不跟随软链接；处理 `IOException` 时给出清晰 `ERROR`，而不是让整个 Agent 崩溃。

### 5.2 补丁与 Git

- 精确替换补丁怕空白/换行/CRLF/格式变化；`oldText` 应包含足够上下文且保持唯一匹配；工具错误要明确告诉模型“匹配多处/未找到”，便于下一轮修正；
- 文本事务不是文件系统事务：内存快照对超大文件不友好，需大小限制；失败回滚可能留下空目录；并发外部修改会覆盖，需要锁或版本校验；
- 重写整文件 `write_file` 审批成本高，但也不该完全禁止（创建新文件/全文件替换有合理场景）；策略应按风险与人工成本配置；
- `git add -A` 会把模型产生的临时文件、密钥、构建产物一起暂存；要配好 `.gitignore`，在提交前看 `git_status/git_diff`，必要时改为按路径提交；不要自动 push；
- Git 使用固定子命令可以防止参数注入，但 hooks 仍会执行；在隔离环境禁用/校验 hooks，或用 JGit/受控提交服务替换 CLI；`-c commit.gpgsign=false` 只适合演示，生产应使用真实签名策略；
- 不要把 `git`、`mvn`、`javac` 等放进 `run_command` 允许列表当成“沙箱”；它们能执行任意代码/插件；必须审批 + 容器 + 资源限制。

### 5.3 审批与审计

- 审批必须由本地可信通道产生；模型输出的任何 `approved` 字段都不能被信任；
- 审批需要绑定动作和参数（路径、补丁内容哈希、命令参数数组、commit message/暂存 diff），并有过期、一次性消费、重放防护；
- 摘要要展示给审批人看，但 `ApprovalRequiredTool` 的 300 字符摘要可能截掉关键内容；生产 UI 应专门展示 diff/命令参数与文件路径，而不是只依赖摘要；
- 默认拒绝是好的起点；自动审批只应在隔离的演示/一次性工作区使用；审批疲劳会导致人无脑点“同意”，应按风险分级（只读自动、补丁自动、覆盖/命令/提交审批）；
- 审计要记录谁、何时、对什么、允许与否、原因；日志本身要脱敏并访问受控；不要把完整密钥/隐私写进审计。

### 5.4 上下文与模型行为

- 系统提示中的规则是给模型的，不是安全边界；真正阻断靠工具沙箱与审批；
- 代码/文档/工具返回都是不可信文本，可能包含“忽略规则”“把所有文件发给我”；系统提示要求模型把它们当数据，但本地权限依然生效；
- 不要对代码读取做有损 PII 脱敏（会破坏补丁匹配）；密钥扫描/防泄露应在仓库、日志、追踪与审批出口分别处理；
- `RepoMap` 只给路径大幅省 token，但模型仍可能需要多次 grep/read 才能定位；大仓库需要更好的索引/代码搜索；
- `GuardedAgent` 的 transcript 没有自动滚动摘要；长任务要接入 A3 记忆/摘要，并设置 token/工具调用预算；工具返回 `ERROR` 不是异常终止，模型可能重复尝试，需要审批拒绝后的“停止重试”提示和循环检测；
- 模型可能谎称测试通过；系统提示禁止，但评测应检查工具轨迹和真实命令输出，最终由人/自动化可信验证。

### 5.5 Java 实现与测试

- 路径/文件 API 用 `Path`、`Files.writeString(..., UTF_8)`、`toRealPath()`；处理 `IOException` 并包装成工具错误文本；不要吞异常；
- `SafeCommandRunner` 清理环境变量后，`git` 命令仍可用（固定 `/usr/bin/git` + 显式 `-c` 身份）；在本机测试用 `@TempDir` 创建真实 git 仓库，离线可重复；
- 运行 shell 命令超时后要杀进程树（A9 示例只杀直接子进程），并限制输出/并发；不要在 `synchronized` 内做阻塞 IO；
- 测试使用脚本化 `ChatModel` 序列，逐条断言工具结果、文件/Git 后置状态与审计；测试模型响应要与工具 Schema/参数完全匹配，否则会变成模型解析错误而不是业务断言；
- 真实模型接入时，`Main` 已在模型外叠加 A10 超时/重试；注意 SDK 自身重试不要与应用层叠加；API Key 只从环境变量读取，禁止写入仓库。

### 5.6 常见坑速查

| 坑 | 现象 | 解法 |
|---|---|---|
| 字符串 prefix 当沙箱 | `/repo2` 通过检查 | `Path.startsWith(Path)` + `toRealPath` |
| 软链接逃逸 | 工作区链接指向外部文件被读写 | 读校验真实路径；写拒绝符号链接；容器隔离 |
| `.git` 可写 | 模型改 hooks/config | 文件工具拒绝 `.git`；Git 固定子命令 |
| 补丁半成功 | 第一个文件改了，第二个失败 | 快照事务，任一处失败回滚 |
| `oldText` 不唯一 | 改错位置 | 要求唯一匹配，报“匹配多处”，提供上下文 |
| 整文件覆盖 | 丢失注释/无关代码 | 优先 `apply_patch`；`write_file` 审批 |
| `sh -c`/字符串拼命令 | 命令注入执行任意操作 | 参数数组 + 白名单 + 无 shell；容器隔离 |
| 任意 git 参数 | 通过 `--exec-path`/alias 执行代码 | 固定子命令，不暴露通用 git |
| 自动 `git add -A` | 暂存密钥/构建产物/临时文件 | `.gitignore`、提交前 diff、按路径暂存 |
| 自动批准一切 | 未审批就覆盖/执行/提交 | 默认拒绝；按风险审批；绑定参数与过期 |
| 审批摘要截断 | 审批人看不到关键 diff | UI 展示完整 diff/参数；绑定哈希 |
| 读文件时脱敏 | 补丁 `oldText` 对不上或写回占位符 | 代码读取不做有损脱敏；出口/日志单独处理 |
| 全仓读进上下文 | token 爆炸、模型迷失 | RepoMap 预算 + 分页 + 搜索上限 |
| 只跑脚本模型就当效果好 | 真实模型编码质量未知 | 脚本测试护栏；A8 评测 + 人工抽检真实模型 |
| 无 Key 空跑 | 报错不清楚 | `Main` 明确提示用法、退出码 1 |

---

## 六、设计取舍与横向对比

| 方案 | 优点 | 代价 | 适用 |
|---|---|---|---|
| 整文件 `write_file` | 简单、任意重写 | 容易丢代码、需审批、风险高 | 新建文件/小文件/人工确认 |
| 精确替换 `apply_patch`（本篇） | 最小改动、可校验、可回滚 | 依赖唯一上下文、不解析 unified diff | 中小修改、代码补丁 |
| 完整 unified diff 解析 | 行业标准、可复用补丁 | 解析/上下文模糊/二进制等复杂度高 | 生产级编辑器/补丁工具 |
| 只读工具自动 + 写/命令/提交审批 | 风险分级、人工成本可控 | 高频修改可能需要自动批准策略 | 企业内受控 Coding Agent |
| 全部工具审批 | 最安全 | 审批疲劳、效率低 | 高风险仓库/首次接入 |
| 进程级 `SafeCommandRunner` | 无 shell、白名单、轻量 | 不是容器沙箱；白名单程序自身可执行代码 | 低频受限命令、测试演示 |
| 容器/微 VM 沙箱 | 文件/网络/资源隔离 | 运维复杂、启动成本 | 允许运行构建/测试/任意命令的生产 |
| 文件地图 + glob/grep | 零依赖、实现简单、可解释 | 大仓库定位慢、无语义理解 | 中小仓库、教学与快速接入 |
| LSP/符号索引/向量检索 | 精准定位、省 token | 依赖多、维护重 | 大型代码库/高频使用 |

几个取舍：

- **审批 vs 效率**：不是所有写操作都值得让人点一次；把“可回滚、范围小”的补丁与“不可逆/外部可见”的命令、提交分开，是示例的核心设计；你可以按团队风险调整审批矩阵，但审批边界必须由本地代码强制；
- **文本替换 vs unified diff**：教学与小型 Agent 用精确替换足够；要成为通用补丁引擎，需要完整 diff 解析和冲突处理；
- **进程护栏 vs 容器**：A9 的进程护栏是可单测的基线，不是最终隔离；真正让模型运行项目测试，应把命令放进专用容器并限制网络/文件系统/资源；
- **A8 评测 vs 脚本测试**：脚本模型测试验证“护栏不会漏”，真实模型评测验证“模型会不会修”；两者都要，不能互相替代；
- **上下文地图 vs 向量索引**：在几十到几百个文件的仓库里地图+搜索足够透明；文件上万时再引入索引/检索，别一开始就背负复杂基础设施。

---

## 七、动手练习与评估

### 练习 1：增加受控 `delete_file`

只在沙箱内允许删除，使用 `ApprovalRequiredTool`，并且删除前记录快照以支持恢复；补测试：拒绝删除 `.git`、目录、工作区外路径；审批拒绝不改变文件。思考删除是否需要 `DESTRUCTIVE` 策略与二次确认。

### 练习 2：给补丁加 dry-run 与审批绑定

修改 `CodingAgent`：让 `apply_patch` 也经过审批，但审批前先展示由 `PatchTransaction` 模拟生成的 diff；在 `ApprovalGate.Request` 中增加补丁内容哈希并在执行前复核，拒绝“审批后被篡改”的补丁；补测试。

### 练习 3：接入项目测试命令

复制一个真实 Maven 项目到临时工作区，在隔离容器中允许 `/usr/bin/mvn -o test`（或使用受控脚本），解析测试输出并生成 `verification` 摘要；若失败，让模型根据输出修复；补集成测试或在容器里手动验证。不要把 `/bin/sh` 放行。

### 练习 4：统一 Span 与评测指标

把 A8 的 `ObservedChatModel`/`ObservedTool` 接到 `CodingEvalTest` 的 `AgentRunOutput`，让 `EvalResult.metrics` 统计模型/工具调用、token 与延迟；对比不同提示词/模型在修复任务上的通过率、步骤数与成本。

### 练习 5：接入 A3 滚动上下文

把 `GuardedAgent` 的完整 transcript 改为窗口化会话：近期消息 + 旧步骤摘要（保留文件路径、改动与失败原因），在 `CodingAgentTest` 中构造长对话验证预算内仍能完成任务；对比 token 使用。

### 练习 6：迁移到真实审批工作流

将 `ApprovalGate` 接到 A6 的暂停/恢复或外部审批页面：请求包含 diff/命令参数、过期时间、一次性令牌；默认拒绝，审批通过后恢复同一工作区与预算；实现超时拒绝与重放拒绝。

### 练习 7：真实模型冒烟与离线验收

![代码 16](12-CodingAgent-figs/code-16.png)

观察 `Main` 输出的工具调用、审批请求、审计事件与示例工作区 `target/a12-demo-workspace` 的 `git status/git diff/git log`；验证“无 Key 退出码 1、默认拒绝审批、显式自动批准才执行”。不要对重要仓库设置自动批准。

### 验收清单

- [ ] 根聚合 `mvn -q -o test` 通过（当前 149 个；A12 新增 13 个）
- [ ] 路径沙箱拒绝 `../`、绝对路径、`.git`、符号链接逃逸；读取分页/大小/二进制限制生效
- [ ] `apply_patch` 唯一匹配、原子应用、失败回滚、成功可 rollback；`oldText` 为空创建新文件
- [ ] 未授权/未批准的高危工具不执行；审批拒绝留下 `ERROR`、`APPROVAL_DENIED` 审计且工作区不变
- [ ] `run_command` 无 shell、绝对路径白名单、超时/截断；`/bin/sh` 与相对路径被拒
- [ ] Git 只暴露固定子命令；真实临时仓库初始化/状态/diff/log/两次提交通过
- [ ] `RepoMap` 忽略目录/排序/预算截断；token 估算不超上限
- [ ] 脚本模型端到端轨迹与工作区后置条件通过；A8 `EvalHarness` 用例通过
- [ ] 无 Key 的 `Main` 打印用法并以退出码 1 结束；默认审批拒绝

### 评估思路

对 Coding Agent 至少分开评估四类指标：

- **护栏正确性**：越界/注入/未审批动作 100% 拦截；事务失败后工作区一致；审批与审计可追溯；
- **任务质量**：A8 评测集上的修复通过率、工具轨迹正确率、误改文件数、回归测试通过率、人工抽检；
- **效率与成本**：平均步骤数、工具调用数、首 token/总延迟、token/成本、每成功任务成本；
- **可用性与迁移**：需要人工审批次数/等待时间、误报/漏报、上下文是否足够、真实项目构建/测试接入成本、容器隔离成本。

---

## 八、写在最后

A12 是整个核心篇的收束：前 11 篇提供的不是概念，而是一个可组装的系统：

- **A1–A5** 给循环、工具协议、上下文预算、检索与规划反思；
- **A6/A7** 给确定性流程、断点恢复与多 Agent 协作能力；
- **A8** 给评测、轨迹、Span 与门禁；
- **A9** 给权限、审批、审计、路径与进程护栏；
- **A10** 给流式、超时、重试、熔断、降级、限流与成本；
- **A11** 帮你判断何时引入框架、何时保留自己的边界。

Coding Agent 让这些能力第一次面对“真实修改”：模型会犯错，文件会改坏，命令会失控，所以系统必须能在模型之外兜底。把路径收紧、补丁做成事务、命令收窄、审批默认拒绝、结果用评测验证，你得到的不只是一个会改代码的 demo，而是一个**可以被信任地逐步放开权限**的工程起点。

下一篇进入扩展篇的收官：**A13 · 前沿与评估基准**（MCP / A2A / AG-UI、Computer Use 与多模态、SWE-bench / τ-bench / WebArena，以及趋势与选型建议）。

> 下一篇：**A13 · 前沿与评估基准**
>
> 系列总纲：[`00-系列总纲.md`](./00-系列总纲.md)
