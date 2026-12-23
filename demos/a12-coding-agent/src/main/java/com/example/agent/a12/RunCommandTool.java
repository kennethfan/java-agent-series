package com.example.agent.a12;

import com.example.agent.core.security.CommandResult;
import com.example.agent.core.security.SafeCommandRunner;
import com.example.agent.core.tool.SideEffect;
import com.example.agent.core.tool.Tool;
import com.example.agent.core.tool.ToolAttributes;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * run_command 工具：走 A9 的 SafeCommandRunner（绝对路径白名单、不经过 shell、
 * 固定工作区、清空环境、超时强杀、输出截断）。在 CodingAgent 中还需要人工审批。
 */
public final class RunCommandTool implements Tool, ToolAttributes {

    private final SafeCommandRunner runner;
    private final ObjectNode schema;

    public RunCommandTool(SafeCommandRunner runner, ObjectMapper mapper) {
        this.runner = Objects.requireNonNull(runner, "runner");
        Objects.requireNonNull(mapper, "mapper");
        this.schema = mapper.createObjectNode();
        this.schema.put("type", "object");
        ArrayNode required = this.schema.putArray("required");
        required.add("command");
        ObjectNode properties = this.schema.putObject("properties");
        ObjectNode command = properties.putObject("command");
        command.put("type", "array");
        command.put("description", "命令及参数列表；首个元素必须是绝对路径白名单可执行文件");
        ObjectNode items = command.putObject("items");
        items.put("type", "string");
    }

    @Override
    public String name() {
        return "run_command";
    }

    @Override
    public String description() {
        return "在受限工作区执行白名单中的绝对路径命令：不经过 shell，参数逐个传入，固定工作区，清空环境，超时强杀，输出截断。"
                + "命令及参数以数组形式提供（例如 [\"/bin/echo\", \"hello\"]）；需要人工审批。这不是完整容器沙箱。";
    }

    @Override
    public JsonNode parameters() {
        return schema;
    }

    @Override
    public SideEffect sideEffect() {
        return SideEffect.WRITE;
    }

    @Override
    public boolean idempotent() {
        return false;
    }

    @Override
    public String execute(JsonNode arguments) {
        if (arguments == null || !arguments.isObject()) {
            throw new IllegalArgumentException("参数校验失败：arguments 必须是 JSON 对象");
        }
        JsonNode commandNode = arguments.get("command");
        if (commandNode == null || !commandNode.isArray() || commandNode.isEmpty()) {
            throw new IllegalArgumentException("参数校验失败：command 必须是非空字符串数组");
        }
        List<String> command = new ArrayList<>();
        for (JsonNode item : commandNode) {
            if (item == null || !item.isTextual()) {
                throw new IllegalArgumentException("参数校验失败：command 元素必须是字符串");
            }
            command.add(item.textValue());
        }
        CommandResult result = runner.run(command);
        return "exitCode=" + result.exitCode() + ", truncated=" + result.truncated() + "\n"
                + result.output();
    }
}
