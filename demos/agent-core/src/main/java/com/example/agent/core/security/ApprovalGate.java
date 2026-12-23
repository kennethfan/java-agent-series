package com.example.agent.core.security;

/**
 * 人工审批门：高危操作（写/破坏性/大额）在真正执行前请求人工决策。
 * 生产实现应接入审批系统/工单/IM，并校验审批人身份、权限与超时；示例用接口隔离便于测试。
 */
public interface ApprovalGate {

    Decision request(Request request);

    /** 审批请求：动作、发起人、已脱敏摘要与唯一 requestId。 */
    record Request(String requestId, String subject, String action, String summary) {

        public Request {
            if (requestId == null || requestId.isBlank()) {
                throw new IllegalArgumentException("requestId 不能为空");
            }
            if (subject == null || subject.isBlank()) {
                throw new IllegalArgumentException("subject 不能为空");
            }
            if (action == null || action.isBlank()) {
                throw new IllegalArgumentException("action 不能为空");
            }
            if (summary == null || summary.isBlank()) {
                throw new IllegalArgumentException("summary 不能为空");
            }
        }
    }

    record Decision(boolean approved, String approver, String comment) {

        public Decision {
            if (approver == null || approver.isBlank()) {
                throw new IllegalArgumentException("approver 不能为空");
            }
            comment = comment == null ? "" : comment;
        }

        public static Decision approved(String approver, String comment) {
            return new Decision(true, approver, comment);
        }

        public static Decision rejected(String approver, String comment) {
            return new Decision(false, approver, comment);
        }
    }
}
