package com.example.agent.core.multi;

import java.util.List;

/**
 * 主管路由器：根据目标、可用 Agent 卡片和已有轨迹，决定下一步委派给谁或结束。
 */
public interface SupervisorRouter {

    RoutingDecision decide(String goal, List<AgentCard> cards, List<TraceEvent> trace);
}
