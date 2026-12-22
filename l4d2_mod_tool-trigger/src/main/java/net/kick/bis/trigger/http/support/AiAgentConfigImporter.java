package net.kick.bis.trigger.http.support;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import net.kick.bis.api.dto.AiAgentConfigDTO;
import net.kick.bis.api.dto.AiAgentConfigImportDTO;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.trigger.http.converter.AiAgentConfigDtoConverter;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 智能体配置导入解析器：把外部 JSON / YAML / draw 拓扑 JSON 解析为前端可回填的 DTO。
 *
 * <p>导入只解析内容，不直接落库；由前端确认后走现有保存流程，避免文件导入误覆盖正在运行的配置。
 * <p>JSON / YAML 支持导出格式（ai.agent.config.tables 包装）以及直接以 agent + module 为顶层的配置；
 * YAML 的 kebab-case 字段会统一转成 camelCase 后映射到配置模型。
 * <p>draw 拓扑 JSON 仅提取子智能体、工作流与 Runner，不包含系统提示词与 API Key。
 */
@Component
public class AiAgentConfigImporter {

    private static final int MAX_TEXT_LENGTH = 2_000_000;
    private static final long MAX_FILE_BYTES = 2L * 1024 * 1024;
    private static final String DRAW_SCHEMA = "l4d2-agent-draw";
    private static final Set<String> SUPPORTED_FORMATS = Set.of("auto", "json", "yaml", "draw");

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AiAgentConfigDtoConverter dtoConverter;

    /**
     * 解析导入文本。
     *
     * @param text 文本内容
     * @param format auto / json / yaml / draw，空值按 auto 处理
     * @return 解析结果（JSON/YAML 返回完整配置与密钥；draw 返回拓扑片段）
     */
    public AiAgentConfigImportDTO parseText(String text, String format) {
        String normalized = normalizeFormat(format);
        String content = cleanText(text);
        if (content.isEmpty()) {
            throw new IllegalArgumentException("导入内容为空");
        }
        if (content.length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException("导入内容过大（上限 2 MB）");
        }
        if ("json".equals(normalized)) {
            return parseJson(content, false);
        }
        if ("yaml".equals(normalized)) {
            return parseYaml(content, false);
        }
        if ("draw".equals(normalized)) {
            return parseDraw(content);
        }
        return parseAuto(content);
    }

    /**
     * 读取本地文件并解析，不修改文件。
     *
     * @param path 文件绝对路径
     * @param format auto / json / yaml / draw
     * @return 解析结果
     */
    public AiAgentConfigImportDTO parseFile(String path, String format) {
        if (StringUtils.isBlank(path)) {
            throw new IllegalArgumentException("文件路径不能为空");
        }
        Path file = Paths.get(path.trim());
        if (!Files.isRegularFile(file)) {
            throw new IllegalArgumentException("导入文件不存在：" + path);
        }
        long size;
        try {
            size = Files.size(file);
        } catch (IOException e) {
            throw new IllegalStateException("读取导入文件失败：" + e.getMessage(), e);
        }
        if (size > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("导入文件过大（上限 2 MB）");
        }
        String text;
        try {
            text = Files.readString(file, StandardCharsets.UTF_8);
        } catch (MalformedInputException e) {
            throw new IllegalArgumentException("导入文件不是有效的 UTF-8 文本");
        } catch (IOException e) {
            throw new IllegalStateException("读取导入文件失败：" + e.getMessage(), e);
        }
        return parseText(text, format);
    }

    private String normalizeFormat(String format) {
        String normalized = StringUtils.isBlank(format) ? "auto" : format.trim().toLowerCase(Locale.ROOT);
        if ("yml".equals(normalized)) {
            normalized = "yaml";
        }
        if (!SUPPORTED_FORMATS.contains(normalized)) {
            throw new IllegalArgumentException("不支持的导入格式：" + format + "（支持 auto / json / yaml / draw）");
        }
        return normalized;
    }

    private String cleanText(String text) {
        if (text == null) {
            return "";
        }
        String cleaned = text;
        if (!cleaned.isEmpty() && cleaned.charAt(0) == '\uFEFF') {
            cleaned = cleaned.substring(1);
        }
        return cleaned.trim();
    }

    // ==================== 自动识别 ====================

    private AiAgentConfigImportDTO parseAuto(String content) {
        // 剪贴板里最常见的是 JSON：先按 JSON 解析，失败后再交给 YAML 解析器（YAML 是 JSON 的超集）
        if (content.startsWith("{") || content.startsWith("[")) {
            try {
                JsonNode root = objectMapper.readTree(content);
                if (root != null) {
                    if (isDrawLike(root)) {
                        return parseDrawRoot(root);
                    }
                    return parseFullConfig(root, "JSON");
                }
            } catch (JsonProcessingException ignored) {
                // 交给下方 YAML 解析器兜底
            }
        }
        try {
            JsonNode root = loadYamlRoot(content, true);
            if (isDrawLike(root)) {
                return parseDrawRoot(root);
            }
            return parseFullConfig(root, "YAML");
        } catch (IllegalArgumentException e) {
            String message = e.getMessage();
            if (message != null
                    && (message.startsWith("未识别到智能体配置结构")
                    || message.startsWith("配置表格")
                    || message.startsWith("导入配置缺少"))) {
                throw e;
            }
            throw new IllegalArgumentException("无法识别导入内容：支持智能体配置 JSON、YAML 或 draw 拓扑 JSON");
        }
    }

    // ==================== JSON / YAML 完整配置 ====================

    private AiAgentConfigImportDTO parseJson(String content, boolean allowDraw) {
        JsonNode root;
        try {
            root = objectMapper.readTree(content);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("JSON 格式不正确，请检查括号、引号与逗号是否配对");
        }
        if (root == null) {
            throw new IllegalArgumentException("导入内容为空");
        }
        if (isDrawLike(root)) {
            if (allowDraw) {
                return parseDrawRoot(root);
            }
            throw new IllegalArgumentException("这是 draw 拓扑 JSON，请使用「导入 draw JSON」");
        }
        return parseFullConfig(root, "JSON");
    }

    private AiAgentConfigImportDTO parseYaml(String content, boolean allowDraw) {
        JsonNode root = loadYamlRoot(content, false);
        if (isDrawLike(root)) {
            if (allowDraw) {
                return parseDrawRoot(root);
            }
            throw new IllegalArgumentException("这是 draw 拓扑 JSON，请使用「导入 draw JSON」");
        }
        return parseFullConfig(root, "YAML");
    }

    private JsonNode loadYamlRoot(String content, boolean autoMode) {
        Object loaded;
        try {
            LoaderOptions loaderOptions = new LoaderOptions();
            loaderOptions.setMaxAliasesForCollections(50);
            loaderOptions.setCodePointLimit(MAX_TEXT_LENGTH);
            Yaml yaml = new Yaml(new SafeConstructor(loaderOptions));
            loaded = yaml.load(content);
        } catch (YAMLException e) {
            throw new IllegalArgumentException(autoMode
                    ? "无法识别导入内容：支持智能体配置 JSON、YAML 或 draw 拓扑 JSON"
                    : "YAML 格式不正确，请检查缩进、冒号与列表写法");
        }
        if (loaded == null) {
            throw new IllegalArgumentException("导入内容为空");
        }
        JsonNode root = objectMapper.valueToTree(loaded);
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("YAML 顶层需要是对象结构");
        }
        return root;
    }

    private AiAgentConfigImportDTO parseFullConfig(JsonNode root, String label) {
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("未识别到智能体配置结构：" + label + " 顶层需要是对象");
        }
        JsonNode tableNode = extractTableNode(root, label);
        JsonNode normalized = normalizeNode(tableNode, null);

        AiAgentConfigTableVO config;
        try {
            ObjectMapper tolerant = objectMapper.copy()
                    .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
            config = tolerant.treeToValue(normalized, AiAgentConfigTableVO.class);
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new IllegalArgumentException("导入配置字段格式不正确，请检查列表与对象字段的类型");
        }
        if (config == null) {
            throw new IllegalArgumentException("无法解析智能体配置");
        }
        if (config.getAgent() == null) {
            throw new IllegalArgumentException("导入配置缺少智能体基础信息（agent）");
        }
        if (config.getModule() == null) {
            throw new IllegalArgumentException("导入配置缺少模块配置（module）");
        }

        String apiKey = null;
        if (config.getModule().getAiApi() != null) {
            apiKey = StringUtils.trimToNull(config.getModule().getAiApi().getApiKey());
            config.getModule().getAiApi().setApiKey(null);
        }
        AiAgentConfigDTO configDTO = dtoConverter.toConfigDTO(config);
        if (configDTO != null && configDTO.getModule() != null && configDTO.getModule().getAiApi() != null) {
            configDTO.getModule().getAiApi().setApiKey(null);
        }
        return AiAgentConfigImportDTO.builder()
                .format("YAML".equals(label) ? "yaml" : "json")
                .config(configDTO)
                .apiKey(apiKey)
                .build();
    }

    /**
     * 从顶层节点取出单份智能体配置表格。
     * 支持导出的 ai.agent.config.tables 包装，也支持直接以 agent + module 为顶层的配置对象。
     */
    private JsonNode extractTableNode(JsonNode root, String label) {
        JsonNode tables = root.path("ai").path("agent").path("config").path("tables");
        if (tables.isObject()) {
            int count = tables.size();
            if (count == 0) {
                throw new IllegalArgumentException("配置表格为空，没有可导入的智能体配置");
            }
            if (count > 1) {
                throw new IllegalArgumentException("配置包含 " + count + " 个智能体，请拆分为单份配置后再导入");
            }
            JsonNode table = tables.elements().next();
            if (table == null || !table.isObject()) {
                throw new IllegalArgumentException("智能体配置表格内容格式不正确");
            }
            return table;
        }
        if (root.has("module") || root.has("agent")
                || root.has("is-enabled") || root.has("isEnabled")
                || root.has("app-name") || root.has("appName")) {
            return root;
        }
        throw new IllegalArgumentException("未识别到智能体配置结构：" + label + " 需要包含 agent 与 module 字段");
    }

    /**
     * 递归把 YAML 风格的 kebab-case 键转为 camelCase；env / headers 这类自由键值映射保持原样，
     * 同时兼容标准 stdio 字段 command（领域模型字段名为 commend）。
     */
    private JsonNode normalizeNode(JsonNode node, String parentKey) {
        if (node == null || node.isNull()) {
            return node;
        }
        if (node.isArray()) {
            ArrayNode array = objectMapper.createArrayNode();
            for (JsonNode item : node) {
                array.add(normalizeNode(item, null));
            }
            return array;
        }
        if (!node.isObject()) {
            return node.deepCopy();
        }
        ObjectNode result = objectMapper.createObjectNode();
        if ("serverParameters".equals(parentKey) && node.has("command") && !node.has("commend")) {
            result.set("commend", node.get("command").deepCopy());
        }
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            String rawKey = entry.getKey();
            String key = toCamelCase(rawKey);
            if ("serverParameters".equals(parentKey) && "command".equals(rawKey)) {
                continue;
            }
            if (("env".equals(key) || "headers".equals(key)) && entry.getValue().isObject()) {
                // 环境变量名、请求头名称不能做 camelCase 转换
                result.set(key, entry.getValue().deepCopy());
            } else {
                result.set(key, normalizeNode(entry.getValue(), key));
            }
        }
        return result;
    }

    private String toCamelCase(String key) {
        if (key == null || key.indexOf('-') < 0) {
            return key;
        }
        String[] parts = key.split("-");
        StringBuilder builder = new StringBuilder(parts[0]);
        for (int i = 1; i < parts.length; i++) {
            if (parts[i].isEmpty()) {
                continue;
            }
            builder.append(Character.toUpperCase(parts[i].charAt(0))).append(parts[i].substring(1));
        }
        return builder.toString();
    }

    // ==================== draw 拓扑 JSON ====================

    private AiAgentConfigImportDTO parseDraw(String content) {
        JsonNode root;
        try {
            root = objectMapper.readTree(content);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("draw 拓扑 JSON 格式不正确，请检查括号、引号与逗号是否配对");
        }
        return parseDrawRoot(root);
    }

    private boolean isDrawLike(JsonNode root) {
        if (root == null || !root.isObject()) {
            return false;
        }
        if (DRAW_SCHEMA.equals(root.path("schema").asText(""))) {
            return true;
        }
        return root.has("nodes") && root.get("nodes").isArray() && !root.has("module");
    }

    private AiAgentConfigImportDTO parseDrawRoot(JsonNode root) {
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("不是有效的 draw 拓扑 JSON：顶层需要是对象");
        }
        String schema = root.path("schema").asText("").trim();
        if (!schema.isEmpty() && !DRAW_SCHEMA.equals(schema)) {
            throw new IllegalArgumentException("不支持的 draw 拓扑格式：" + schema);
        }
        JsonNode nodes = root.get("nodes");
        if (nodes == null || !nodes.isArray()) {
            throw new IllegalArgumentException("不是有效的 draw 拓扑 JSON：缺少 nodes 数组");
        }

        Map<String, AiAgentConfigDTO.Module.Agent> agents = new LinkedHashMap<>();
        Map<String, AiAgentConfigDTO.Module.AgentWorkflow> workflows = new LinkedHashMap<>();
        for (JsonNode node : nodes) {
            if (node == null || !node.isObject()) {
                continue;
            }
            String kind = text(node, "kind").toLowerCase(Locale.ROOT);
            String name = text(node, "name");
            if (name.isEmpty()) {
                continue;
            }
            if ("agent".equals(kind) && !agents.containsKey(name)) {
                AiAgentConfigDTO.Module.Agent agent = new AiAgentConfigDTO.Module.Agent();
                agent.setName(name);
                String description = text(node, "description");
                if (!description.isEmpty()) {
                    agent.setDescription(description);
                }
                String outputKey = text(node, "outputKey");
                if (!outputKey.isEmpty()) {
                    agent.setOutputKey(outputKey);
                }
                // 兼容在 draw JSON 中手动补充 instruction 的情况；导出文件默认不包含
                if (node.hasNonNull("instruction") && node.get("instruction").isTextual()) {
                    String instruction = node.get("instruction").asText();
                    if (StringUtils.isNotBlank(instruction)) {
                        agent.setInstruction(instruction);
                    }
                }
                agents.put(name, agent);
            } else if ("workflow".equals(kind) && !workflows.containsKey(name)) {
                AiAgentConfigDTO.Module.AgentWorkflow workflow = new AiAgentConfigDTO.Module.AgentWorkflow();
                workflow.setType(normalizeWorkflowType(firstText(node, "workflowType", "type")));
                workflow.setName(name);
                String description = text(node, "description");
                if (!description.isEmpty()) {
                    workflow.setDescription(description);
                }
                workflow.setMaxIterations(positiveInt(node.get("maxIterations"), 3));
                workflow.setSubAgents(stringList(node.get("subAgents")));
                workflow.setConnections(parseDrawConnections(node.get("connections")));
                workflows.put(name, workflow);
            }
        }
        if (agents.isEmpty() && workflows.isEmpty()) {
            throw new IllegalArgumentException("draw 拓扑中没有可导入的子智能体或工作流节点");
        }

        AiAgentConfigDTO.Module.Runner runner = null;
        JsonNode runnerNode = root.get("runner");
        if (runnerNode != null && runnerNode.isObject()) {
            runner = new AiAgentConfigDTO.Module.Runner();
            String runnerAgentName = text(runnerNode, "agentName");
            if (!runnerAgentName.isEmpty()) {
                runner.setAgentName(runnerAgentName);
            }
            List<String> pluginList = stringList(runnerNode.get("pluginNameList"));
            if (!pluginList.isEmpty()) {
                runner.setPluginNameList(pluginList);
            }
        }
        String entry = text(root, "entry");
        if (runner == null && !entry.isEmpty()) {
            runner = new AiAgentConfigDTO.Module.Runner();
            runner.setAgentName(entry);
        } else if (runner != null && StringUtils.isBlank(runner.getAgentName()) && !entry.isEmpty()) {
            runner.setAgentName(entry);
        }

        return AiAgentConfigImportDTO.builder()
                .format("draw")
                .entry(entry.isEmpty() ? (runner == null ? null : runner.getAgentName()) : entry)
                .agents(new ArrayList<>(agents.values()))
                .agentWorkflows(new ArrayList<>(workflows.values()))
                .runner(runner)
                .build();
    }

    private List<AiAgentConfigDTO.Module.AgentWorkflowConnection> parseDrawConnections(JsonNode node) {
        if (node == null || !node.isArray()) {
            return null;
        }
        List<AiAgentConfigDTO.Module.AgentWorkflowConnection> result = new ArrayList<>();
        for (JsonNode item : node) {
            if (item == null || !item.isObject()) {
                continue;
            }
            String to = text(item, "to");
            if (to.isEmpty()) {
                continue;
            }
            AiAgentConfigDTO.Module.AgentWorkflowConnection connection = new AiAgentConfigDTO.Module.AgentWorkflowConnection();
            String from = text(item, "from");
            connection.setFrom(from.isEmpty() ? null : from);
            connection.setTo(to);
            result.add(connection);
        }
        return result;
    }

    private String normalizeWorkflowType(String type) {
        String normalized = type == null ? "" : type.trim().toLowerCase(Locale.ROOT);
        if ("parallel".equals(normalized) || "loop".equals(normalized) || "sequential".equals(normalized)) {
            return normalized;
        }
        return "sequential";
    }

    private int positiveInt(JsonNode node, int fallback) {
        if (node == null || node.isNull()) {
            return fallback;
        }
        int value = fallback;
        if (node.isNumber()) {
            value = node.asInt(fallback);
        } else if (node.isTextual()) {
            try {
                value = Integer.parseInt(node.asText("").trim());
            } catch (NumberFormatException ignored) {
                value = fallback;
            }
        }
        return value > 0 ? value : fallback;
    }

    private String firstText(JsonNode node, String firstField, String secondField) {
        String value = text(node, firstField);
        return value.isEmpty() ? text(node, secondField) : value;
    }

    private String text(JsonNode node, String field) {
        if (node == null) {
            return "";
        }
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || !value.isValueNode()) {
            return "";
        }
        return value.asText("").trim();
    }

    private List<String> stringList(JsonNode arrayNode) {
        List<String> result = new ArrayList<>();
        if (arrayNode == null || !arrayNode.isArray()) {
            return result;
        }
        for (JsonNode item : arrayNode) {
            if (item == null || item.isNull() || !item.isValueNode()) {
                continue;
            }
            String value = item.asText("").trim();
            if (!value.isEmpty()) {
                result.add(value);
            }
        }
        return result;
    }
}