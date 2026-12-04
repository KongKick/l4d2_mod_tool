package net.kick.bis.domain.agent.service.optimize;

/*
 * 文件职责：把多个同名 "Skill" 工具回调合并为一个，并按技能名路由到具体回调。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：Jackson（解析 toolInput JSON）、Spring AI ToolCallback/ToolDefinition。
 * 被谁调用：ChatModelNode 在装配技能时 new 出来塞进 OpenAiChatOptions。
 * 数据来源/去向：SkillsTool 生成的多个回调 → 合并定义与路由表 → 模型调用时按 command 分发。
 * 结构说明：手工 new 的不可变对象，非 Spring Bean。
 */

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 合并多个同名 "Skill" 工具回调：统一工具定义，并按技能名路由到对应回调，
 * 避免多个技能工具同时注册时的名称冲突
 *
 * <p>职责边界：只做名称合并与按名分发，不改动各技能的输入/输出语义。
 * <p>生命周期：随一次装配 new 建，之后作为 ChatOptions 的一部分长期存活。
 * <p>线程安全：构造完成后字段全为 final 且集合不可变，可并发 call。
 * <p>可变状态：无。
 */
public class MergedSkillsToolCallback implements ToolCallback {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final List<ToolCallback> delegates;
    private final Map<String, ToolCallback> skillToCallback;
    private final ToolDefinition mergedDefinition;

    /**
     * @param delegates 两个或多个名称均为 "Skill" 的原始 ToolCallback
     * @throws IllegalArgumentException 列表为空或不同回调间存在重复技能名
     */
    public MergedSkillsToolCallback(List<ToolCallback> delegates) {
        if (delegates == null || delegates.isEmpty()) {
            throw new IllegalArgumentException("delegates must not be empty");
        }
        this.delegates = List.copyOf(delegates);
        this.skillToCallback = buildSkillRoutingTable(delegates);
        this.mergedDefinition = buildMergedDefinition(delegates);
    }

    /**
     * 从每个原始 ToolCallback 的 description 中提取技能名。
     * SkillsTool 的描述模板通常包含 <available_skills> 块，技能名以 "- name" 或 "name:" 等形式出现。
     * 如果无法可靠提取，路由表会为空，call() 将退化为按顺序尝试。
     */
    private Map<String, ToolCallback> buildSkillRoutingTable(List<ToolCallback> callbacks) {
        Map<String, ToolCallback> table = new LinkedHashMap<>();
        for (ToolCallback cb : callbacks) {
            Set<String> names = extractSkillNames(cb.getToolDefinition().description());
            for (String name : names) {
                if (table.containsKey(name)) {
                    throw new IllegalArgumentException(
                            "Duplicate skill name across delegates: " + name);
                }
                table.put(name, cb);
            }
        }
        return table;
    }

    /**
     * 简单地从描述文本中提取技能名。
     * 实际使用时请根据你的 SkillsTool 版本输出的描述格式调整此方法。
     *
     * TODO(重构): 用正则从自然语言 description 里反推技能名，格式一变（换行/大小写/前缀）就静默失效，
     * 退化成“按顺序尝试”；建议让 SkillsTool 暴露结构化技能清单，或由配置侧直接提供技能名。
     */
    private Set<String> extractSkillNames(String description) {
        if (description == null) return Set.of();
        Set<String> names = new LinkedHashSet<>();
        // 匹配常见的技能名行格式： "- skill-name" 或 "name: skill-name"
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?m)^\\s*[-*]?\\s*([a-z0-9][a-z0-9-]{0,63})\\s*$")
                .matcher(description);
        while (m.find()) {
            names.add(m.group(1));
        }
        // 也匹配 "name: xxx" 形式
        java.util.regex.Matcher m2 = java.util.regex.Pattern
                .compile("name:\\s*([a-z0-9][a-z0-9-]{0,63})")
                .matcher(description);
        while (m2.find()) {
            names.add(m2.group(1));
        }
        return names;
    }

    /**
     * 合并多个 ToolDefinition：
     * - name 固定为 "Skill"（不能变，模型看到的就是这个）
     * - description 拼接所有原始描述，确保模型能看到全部可用技能
     * - inputSchema 复用第一个非空的 schema（SkillsTool 的输入结构是统一的 command 字段）
     */
    private ToolDefinition buildMergedDefinition(List<ToolCallback> callbacks) {
        String mergedDescription = callbacks.stream()
                .map(cb -> cb.getToolDefinition().description())
                .filter(Objects::nonNull)
                .collect(Collectors.joining("\n\n---\n\n"));

        String inputSchema = callbacks.stream()
                .map(cb -> cb.getToolDefinition().inputSchema())
                .filter(s -> s != null && !s.isBlank())
                .findFirst()
                .orElse("{\"type\":\"object\",\"properties\":{\"command\":{\"type\":\"string\"}},\"required\":[\"command\"]}");

        return ToolDefinition.builder()
                .name("Skill")
                .description(mergedDescription)
                .inputSchema(inputSchema)
                .build();
    }

    /**
     * @return 合并后的工具定义（name 固定 "Skill"，description 为各原始描述拼接）
     */
    @Override
    public ToolDefinition getToolDefinition() {
        return mergedDefinition;
    }

    /**
     * 按 toolInput 中的 command 字段路由到对应技能回调。
     *
     * @param toolInput 模型给出的工具入参 JSON（标准格式 {"command":"skill-name"}）
     * @return 命中回调的返回结果
     * @throws IllegalStateException 路由未命中且所有回调都失败时
     * 副作用：可能触发技能实现的外部 IO（由具体回调决定）。
     */
    @Override
    public String call(String toolInput) {
        String skillName = parseSkillName(toolInput);

        if (skillName != null && skillToCallback.containsKey(skillName)) {
            return skillToCallback.get(skillName).call(toolInput);
        }

        // 路由表未命中时，按顺序尝试，返回第一个成功的结果
        for (ToolCallback cb : delegates) {
            try {
                String result = cb.call(toolInput);
                if (result != null) return result;
            } catch (Exception ignored) {
                // TODO(重构): 这里吞掉所有异常继续尝试下一个回调，真正的技能内部错误会被丢弃，
                // 最终只报“无人能处理”；建议记录并保留首个异常，作为最终失败原因抛出。
                // 继续尝试下一个
            }
        }
        throw new IllegalStateException(
                "No delegate could handle skill: " + skillName + ", input: " + toolInput);
    }

    /**
     * 从 toolInput JSON 中解析 command 字段。
     * SkillsTool 的标准调用格式是 {"command":"skill-name"}。
     */
    private String parseSkillName(String toolInput) {
        if (toolInput == null || toolInput.isBlank()) return null;
        try {
            JsonNode node = MAPPER.readTree(toolInput);
            JsonNode command = node.get("command");
            return command != null && command.isTextual() ? command.asText() : null;
        } catch (Exception e) {
            return null;
        }
    }
}