package com.example.agent.a05;

import com.example.agent.core.annotation.AgentTool;
import com.example.agent.core.annotation.AgentToolParam;
import com.example.agent.core.tool.SideEffect;

/**
 * A5 示例工具：只读、幂等、不联网的旅行规划数据。
 */
public class TravelTools {

    @AgentTool(name = "lookup_attractions",
            description = "查询城市的主要景点建议（只读，不联网）。",
            sideEffect = SideEffect.READ_ONLY, idempotent = true)
    public String lookupAttractions(
            @AgentToolParam(name = "city", description = "城市名，例如 杭州") String city) {
        if (city != null && city.contains("杭州")) {
            return "杭州推荐景点：西湖、灵隐寺、浙江省博物馆（周一闭馆）。";
        }
        return city + "推荐景点：市中心历史街区、城市博物馆、当地公园。";
    }

    @AgentTool(name = "check_weather",
            description = "查询城市未来三天天气（只读，不联网，示例数据）。",
            sideEffect = SideEffect.READ_ONLY, idempotent = true)
    public String checkWeather(
            @AgentToolParam(name = "city", description = "城市名，例如 杭州") String city) {
        if (city != null && city.contains("杭州")) {
            return "杭州未来三天多云，12–20℃，适合户外与室内结合。";
        }
        return city + "未来三天天气多变，建议出发前再查。";
    }

    @AgentTool(name = "estimate_cost",
            description = "估算城市旅行预算（只读，粗略估算，不含大交通）。",
            sideEffect = SideEffect.READ_ONLY, idempotent = true)
    public String estimateCost(
            @AgentToolParam(name = "city", description = "城市名，例如 杭州") String city,
            @AgentToolParam(name = "days", description = "旅行天数，例如 3") int days) {
        int perDay = (city != null && city.contains("杭州")) ? 600 : 800;
        return city + " " + days + " 天预算约 " + (perDay * days) + " 元（不含大交通）。";
    }
}
