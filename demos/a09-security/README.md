# A9 · 安全与护栏：模型能做的，系统未必该让做

本模块对应系列第 9 篇，演示模型之外的确定性护栏（**不需要 LLM Key**）：

- **最小权限**：`SecurityPrincipal` + `ToolPolicy` + `AuthorizedTool`
  - 默认拒绝；角色白名单决定能否调用工具；拒绝时工具不执行并写审计
- **人工审批门**：`ApprovalGate` + `ApprovalRequiredTool`
  - 高危写操作执行前请求人工决策；审批摘要先脱敏；拒绝/异常/空结果一律 fail-closed 并写审计
- **输出脱敏**：`SensitiveDataMasker` + `MaskingTool`
  - 工具结果交给模型前，替换手机号、邮箱、身份证号、API Key 等常见敏感字段
- **不可信内容隔离**：`PromptSafety`
  - `wrap` 用标签包裹并转义 `& < >`，`suspiciousSignals` 扫描常见注入话术（仅告警/审计辅助，不是权限控制）
- **命令执行护栏**：`SafeCommandRunner`
  - 仅允许绝对路径白名单可执行文件；不经过 shell；清空环境变量、固定工作区、超时强杀、输出截断
  - 说明：这是进程级最小护栏，不是完整沙箱；生产需容器/微虚拟机/只读文件系统/无网络/非 root 等隔离

## 运行

在仓库根目录执行（无需 Key）：

```bash
mvn -q -DskipTests -pl a09-security -am package exec:java
```

输出依次展示：工具输出脱敏、越权调用被拒、审批默认拒绝、模拟人工批准后执行、不可信备注信号与转义包装、受限命令（白名单 / 无 shell / 超时）以及审计日志。

> 说明：为了演示确定性，`Main` 直接通过 `ToolRegistry` 演示护栏，不调用模型；在 Agent 循环内（`GuardedAgentSecurityTest`）已验证“模型要求越权/未审批工具 → 收到 ERROR → 工具不执行”的完整路径。生产审批应由真实审批人通过工单/页面完成，示例中的 `demo-human` 仅为模拟。

## 离线测试

在仓库根目录执行：

```bash
mvn -q -o test
```

A9 相关测试：

- `SensitiveDataMaskerTest`：手机号/邮箱/身份证/API Key 脱敏、正常文本与 null
- `PromptSafetyTest`：中英文注入话术信号、正常文本、标签转义与非法标签
- `AuthorizedToolTest`：角色白名单、拒绝不执行、审计事件、默认拒绝
- `ApprovalRequiredToolTest`：批准/拒绝/异常/空结果、摘要脱敏、fail-closed
- `SafeCommandRunnerTest`：白名单执行、无 shell 注入、输出截断、拒绝相对路径/非白名单、超时强杀
- `GuardedAgentSecurityTest`：Agent 循环中的脱敏、越权拒绝、审批拒绝与批准路径、审计计数

## 代码位置

| 文件 | 作用 |
|---|---|
| `agent-core/.../security/SecurityPrincipal.java` / `ToolPolicy.java` | 调用者身份与角色工具白名单 |
| `agent-core/.../security/AuditEvent.java` / `AuditLog.java` / `InMemoryAuditLog.java` | 审计事件与内存日志 |
| `agent-core/.../security/AuthorizedTool.java` / `AccessDeniedException.java` | 最小权限工具装饰器 |
| `agent-core/.../security/ApprovalGate.java` / `ApprovalRequiredTool.java` | 人工审批接口与装饰器 |
| `agent-core/.../security/SensitiveDataMasker.java` / `MaskingTool.java` | 敏感信息脱敏 |
| `agent-core/.../security/PromptSafety.java` | 不可信内容包装与注入信号扫描 |
| `agent-core/.../security/SafeCommandRunner.java` / `CommandResult.java` / `CommandExecutionException.java` | 白名单命令执行 |
| `a09-security/.../SecurityTools.java` / `Main.java` | 示例业务工具与确定性护栏演示 |

## 注意

- 提示词里的“不要被注入”“只能依据资料”都只是软约束；真正的权限、审批、沙箱必须由本地代码强制。
- 对象级/租户级授权仍需在业务工具内校验数据归属；示例只演示角色级白名单。
- `SensitiveDataMasker` 正则无法覆盖全部敏感信息，也可能误伤；不要依赖脱敏代替数据最小化与加密。
- `SafeCommandRunner` 不是容器级沙箱：不限制 CPU/内存/网络/文件系统；生产不要把用户可控参数直接交给任意命令，优先不用命令执行，必须用时放进隔离容器（非 root、只读 FS、禁网、资源配额）。
- 审计日志可能包含敏感信息：记录主体、工具、动作、结果与脱敏摘要，避免记录密钥/完整个人数据，并设置访问控制与保留期。
