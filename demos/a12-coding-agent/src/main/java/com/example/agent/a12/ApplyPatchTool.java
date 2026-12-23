package com.example.agent.a12;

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
 * apply_patch 工具：接受 changes 数组，每项 {path, oldText, newText}。
 * 使用 PatchTransaction 原子应用；任何一项校验/写入失败都不会留下部分修改。
 */
public final class ApplyPatchTool implements Tool, ToolAttributes {

    private static final int MAX_EDITS = 20;

    private final WorkspaceSandbox sandbox;
    private final ObjectMapper mapper;
    private final ObjectNode schema;

    public ApplyPatchTool(WorkspaceSandbox sandbox, ObjectMapper mapper) {
        this.sandbox = Objects.requireNonNull(sandbox, "sandbox");
        this.mapper = Objects.requireNonNull(mapper, "mapper");
        this.schema = buildSchema(mapper);
    }

    private static ObjectNode buildSchema(ObjectMapper mapper) {
        ObjectNode schema = mapper.createObjectNode();
        schema.put("type", "object");
        ArrayNode required = schema.putArray("required");
        required.add("changes");
        ObjectNode properties = schema.putObject("properties");
        ObjectNode changes = properties.putObject("changes");
        changes.put("type", "array");
        changes.put("minItems", 1);
        changes.put("maxItems", MAX_EDITS);
        changes.put("description", "原子补丁列表；按顺序应用，任何一处失败全部回滚");
        ObjectNode item = changes.putObject("items");
        item.put("type", "object");
        ArrayNode itemRequired = item.putArray("required");
        itemRequired.add("path");
        itemRequired.add("oldText");
        itemRequired.add("newText");
        ObjectNode itemProps = item.putObject("properties");
        itemProps.putObject("path").put("type", "string")
                .put("description", "相对工作区路径");
        itemProps.putObject("oldText").put("type", "string")
                .put("description", "必须恰好出现一次的原文；为空字符串表示创建不存在的新文件");
        itemProps.putObject("newText").put("type", "string")
                .put("description", "替换后的文本（或新文件内容）");
        return schema;
    }

    @Override
    public String name() {
        return "apply_patch";
    }

    @Override
    public String description() {
        return "原子应用多处文本替换补丁：changes 为 [{path, oldText, newText}]；oldText 必须在文件内恰好出现一次（提供足够上下文避免歧义），"
                + "oldText 为空字符串表示创建不存在的新文件。任何一处失败全部回滚。修改代码优先用它，而不是整文件覆盖。";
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
        JsonNode changesNode = arguments.get("changes");
        if (changesNode == null || !changesNode.isArray()) {
            throw new IllegalArgumentException("参数校验失败：changes 必须是数组");
        }
        if (changesNode.isEmpty() || changesNode.size() > MAX_EDITS) {
            throw new IllegalArgumentException("changes 条数必须在 1.." + MAX_EDITS + " 之间");
        }
        List<PatchTransaction.Edit> edits = new ArrayList<>();
        for (JsonNode node : changesNode) {
            if (node == null || !node.isObject()) {
                throw new IllegalArgumentException("changes 每一项必须是对象");
            }
            JsonNode path = node.get("path");
            JsonNode oldText = node.get("oldText");
            JsonNode newText = node.get("newText");
            if (path == null || !path.isTextual()
                    || oldText == null || !oldText.isTextual()
                    || newText == null || !newText.isTextual()) {
                throw new IllegalArgumentException("changes 每一项需要字符串字段 path、oldText、newText");
            }
            edits.add(new PatchTransaction.Edit(path.textValue(), oldText.textValue(), newText.textValue()));
        }
        List<String> changed = new PatchTransaction(sandbox).apply(edits);
        return "补丁已原子应用：" + String.join(", ", changed);
    }
}
