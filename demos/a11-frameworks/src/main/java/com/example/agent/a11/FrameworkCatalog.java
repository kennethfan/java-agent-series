package com.example.agent.a11;

import java.util.List;
import java.util.Optional;

/**
 * 2026-12-22 写作时从 Maven Central maven-metadata.xml 核实并锁定的稳定版本目录。
 * 说明：LangGraph4j 元数据 latest 为 2.0.0-beta3，但它是预发布；此处锁定最后稳定版 1.9.15。
 */
public final class FrameworkCatalog {

    public static final FrameworkProfile SPRING_AI = new FrameworkProfile(
            "spring-ai", "Spring AI",
            "org.springframework.ai", "spring-ai-openai", "2.1.1",
            17, FrameworkProfile.Kind.FRAMEWORK,
            "Spring 生态统一抽象：ChatClient、Advisor、Tool Calling、结构化输出；Spring Boot 团队优先",
            "绑定 Spring Framework 7.x；核对 Spring Boot 与 Jackson 版本，依赖树较重");

    public static final FrameworkProfile LANGCHAIN4J = new FrameworkProfile(
            "langchain4j", "LangChain4j",
            "dev.langchain4j", "langchain4j-open-ai", "1.25.0",
            17, FrameworkProfile.Kind.FRAMEWORK,
            "独立于 Spring，模块化清晰：ChatModel、AiServices、Memory、RAG、Tool 注解；Java 团队常用",
            "版本迭代快，部分流式扩展仍是 beta；注意 Jackson 2.23 等依赖升级");

    public static final FrameworkProfile OPENAI_JAVA = new FrameworkProfile(
            "openai-java", "openai-java",
            "com.openai", "openai-java", "5.10.0",
            8, FrameworkProfile.Kind.MODEL_SDK,
            "官方低层 OpenAI SDK，类型安全、请求响应贴近协议；适合自建轻量内核或只需要模型调用",
            "不是 Agent 框架：工具循环、记忆、评测要自己写；Kotlin 实现、jar 与依赖体积较大");

    public static final FrameworkProfile ADK_JAVA = new FrameworkProfile(
            "adk-java", "Google ADK for Java",
            "com.google.adk", "google-adk", "2.0.1",
            17, FrameworkProfile.Kind.FRAMEWORK,
            "code-first Agent/多 Agent/工具/编排/评测；需要 Google 生态或 ADK 运行时约定时优先",
            "依赖树覆盖 Google Cloud、Anthropic、MCP、Docker 等，较重；框架绑定与升级成本要评估");

    public static final FrameworkProfile EMBABEL = new FrameworkProfile(
            "embabel", "Embabel Agent",
            "com.embabel.agent", "embabel-agent-api", "1.5.5",
            21, FrameworkProfile.Kind.FRAMEWORK,
            "Kotlin 实现的 Spring 生态 Agent 框架：@Agent/@Action/@AchievesGoal、目标驱动规划",
            "字节码 major 65：要求 Java 21，超出本系列 JDK 17 基线；需先确认升级路径");

    public static final FrameworkProfile LANGGRAPH4J = new FrameworkProfile(
            "langgraph4j", "LangGraph4j",
            "org.bsc.langgraph4j", "langgraph4j-core", "1.9.15",
            17, FrameworkProfile.Kind.GRAPH,
            "轻量状态图/检查点编排，适合显式工作流与可恢复执行；不是全套 Agent 框架",
            "2.0.0-beta3 是预发布未采用；与自有内核组合良好，记忆/工具/模型接入需另外搭配");

    public static final List<FrameworkProfile> ALL = List.of(
            SPRING_AI, LANGCHAIN4J, OPENAI_JAVA, ADK_JAVA, EMBABEL, LANGGRAPH4J);

    private FrameworkCatalog() {
    }

    /** 写作时锁定的全部稳定版快照。 */
    public static List<FrameworkProfile> verified() {
        return ALL;
    }

    /** 按目标 JDK 版本过滤可运行的框架（Embabel 1.5.5 在 JDK 17 下会被排除）。 */
    public static List<FrameworkProfile> compatibleWith(int javaVersion) {
        return ALL.stream().filter(profile -> profile.supportsJava(javaVersion)).toList();
    }

    public static Optional<FrameworkProfile> byId(String id) {
        return ALL.stream().filter(profile -> profile.id().equals(id)).findFirst();
    }

    public static List<FrameworkProfile> ofKind(FrameworkProfile.Kind kind) {
        return ALL.stream().filter(profile -> profile.kind() == kind).toList();
    }
}
