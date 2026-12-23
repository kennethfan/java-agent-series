package com.example.agent.a13;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 三个代表基准的速查卡：它们分别测软件工程修复、工具-用户政策交互与真实网页任务。
 * 这里只放稳定的评测对象/指标/边界，不写具体排行榜分数——分数随模型、harness 与时间变化，
 * 引用前应查看官方榜单与论文设置。
 */
public final class BenchmarkCatalog {

    public record BenchmarkCard(String id, String name, String domain, String unit,
                                String primaryMetric, String whatItTests, String limits) {

        public BenchmarkCard {
            requireText(id, "id");
            requireText(name, "name");
            requireText(domain, "domain");
            requireText(unit, "unit");
            requireText(primaryMetric, "primaryMetric");
            requireText(whatItTests, "whatItTests");
            requireText(limits, "limits");
        }
    }

    public static final BenchmarkCard SWE_BENCH_VERIFIED = new BenchmarkCard(
            "swe-bench-verified",
            "SWE-bench Verified",
            "软件工程：真实 GitHub issue 与代码仓库补丁",
            "issue + 代码库 → 候选补丁，执行项目测试",
            "resolve rate（修复通过目标测试的实例比例）；多次采样可报告 pass@k",
            "代码定位、补丁生成、测试闭环；Verified 是经人工核验的子集",
            "以 Python 开源仓库为主；依赖测试 harness 与防污染；不测产品、权限与多轮协作");

    public static final BenchmarkCard TAU_BENCH = new BenchmarkCard(
            "tau-bench",
            "τ-bench",
            "工具-用户多轮交互（零售、航空等）",
            "任务 + 模拟用户 + 工具 API + 领域政策",
            "任务成功率与 pass^k（多次独立尝试全部成功的可靠性）",
            "工具调用、政策遵循、与用户澄清及状态管理",
            "模拟用户与环境有偏差；领域/任务集有限；政策和工具会演进");

    public static final BenchmarkCard WEB_ARENA = new BenchmarkCard(
            "webarena",
            "WebArena",
            "浏览器 Web 任务：自托管真实应用（电商、论坛、代码托管、CMS、地图等）",
            "自然语言任务 → 浏览器操作与最终状态",
            "任务成功率（按功能正确性/执行结果验证）",
            "网页导航、检索、表单、多步 Browser Use / Computer Use",
            "环境搭建与运行成本高；任务集固定；对纯视觉/桌面交互覆盖有限");

    public static final List<BenchmarkCard> ALL =
            List.of(SWE_BENCH_VERIFIED, TAU_BENCH, WEB_ARENA);

    private BenchmarkCatalog() {
    }

    public static Optional<BenchmarkCard> byId(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        return ALL.stream().filter(card -> card.id().equals(id)).findFirst();
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " 不能为空");
        }
    }
}
