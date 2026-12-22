package net.kick.bis.trigger.http.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.Tag;
import org.yaml.snakeyaml.representer.Representer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 智能体配置导出器：把数据库中已保存的权威配置转换为 JSON / YAML / draw 拓扑 JSON，并可写入本地文件。
 *
 * <p>JSON 导出与数据库 config_json 保持同一套字段结构，但包含真实 apiKey，便于备份或迁移后直接使用；
 * YAML 导出采用 ai.agent.config.tables 结构，可直接作为智能体配置文件重新载入；
 * draw 导出只包含高级配置拓扑画布节点与连线，不包含系统提示词与密钥。
 */
@Component
public class AiAgentConfigExporter {

    public static final String FORMAT_JSON = "json";
    public static final String FORMAT_YAML = "yaml";
    public static final String FORMAT_DRAW = "draw";

    private static final String DRAW_SCHEMA = "l4d2-agent-draw";
    private static final int DRAW_SCHEMA_VERSION = 1;

    @Autowired
    private ObjectMapper objectMapper;

    /**
     * 生成导出文本。
     *
     * @param config 已保存的智能体配置（含真实密钥）
     * @param format 导出格式：json / yaml / yml / draw，空值按 json 处理
     * @return 格式化文本
     */
    public String export(AiAgentConfigTableVO config, String format) {
        if (config == null) {
            throw new IllegalArgumentException("智能体配置不能为空");
        }
        String normalized = normalizeFormat(format);
        try {
            if (FORMAT_JSON.equals(normalized)) {
                return toJson(config);
            }
            if (FORMAT_YAML.equals(normalized)) {
                return toYaml(config);
            }
            return toDrawJson(config);
        } catch (IOException e) {
            throw new IllegalStateException("生成智能体配置导出内容失败：" + e.getMessage(), e);
        }
    }

    /**
     * 把导出内容写入本地文件（UTF-8，覆盖写）。
     *
     * @param config 已保存的智能体配置
     * @param path 目标文件路径
     * @param format 导出格式
     * @return 写入后的文件绝对路径
     */
    public String writeFile(AiAgentConfigTableVO config, String path, String format) {
        if (StringUtils.isBlank(path)) {
            throw new IllegalArgumentException("文件路径不能为空");
        }
        String normalized = normalizeFormat(format);
        Path file = Paths.get(path.trim());
        Path fileName = file.getFileName();
        if (fileName == null) {
            throw new IllegalArgumentException("文件路径不能为空");
        }
        String lowerName = fileName.toString().toLowerCase(Locale.ROOT);
        if (FORMAT_JSON.equals(normalized) && !lowerName.endsWith(".json")) {
            throw new IllegalArgumentException("JSON 配置只支持 .json 文件");
        }
        if (FORMAT_YAML.equals(normalized) && !(lowerName.endsWith(".yaml") || lowerName.endsWith(".yml"))) {
            throw new IllegalArgumentException("YAML 配置只支持 .yaml 或 .yml 文件");
        }
        if (FORMAT_DRAW.equals(normalized) && !lowerName.endsWith(".json")) {
            throw new IllegalArgumentException("draw 拓扑只支持 .json 文件");
        }
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null && !Files.isDirectory(parent)) {
            throw new IllegalStateException("目标目录不存在：" + parent);
        }
        try {
            Files.writeString(file, export(config, normalized), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("写入智能体配置文件失败：" + e.getMessage(), e);
        }
        return file.toAbsolutePath().toString();
    }

    private String normalizeFormat(String format) {
        String normalized = StringUtils.isBlank(format) ? FORMAT_JSON : format.trim().toLowerCase(Locale.ROOT);
        if ("yml".equals(normalized)) {
            return FORMAT_YAML;
        }
        if (!FORMAT_JSON.equals(normalized) && !FORMAT_YAML.equals(normalized) && !FORMAT_DRAW.equals(normalized)) {
            throw new IllegalArgumentException("不支持的导出格式：" + format + "（支持 json / yaml / draw）");
        }
        return normalized;
    }

    // ==================== JSON ====================

    private String toJson(AiAgentConfigTableVO config) throws IOException {
        // 与 config_json 字段结构一致；这里不去 apiKey，便于导出后迁移或恢复模型接入
        ObjectNode root = objectMapper.valueToTree(config);
        return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(root) + "\n";
    }

    // ==================== YAML ====================

    private String toYaml(AiAgentConfigTableVO config) {
        Map<String, Object> table = new LinkedHashMap<>();
        table.put("is-enabled", !Boolean.FALSE.equals(config.getIsEnabled()));
        putIfNotBlank(table, "app-name", config.getAppName());

        AiAgentConfigTableVO.Agent agent = config.getAgent();
        if (agent != null) {
            Map<String, Object> agentMap = new LinkedHashMap<>();
            putIfNotBlank(agentMap, "agent-id", agent.getAgentId());
            putIfNotBlank(agentMap, "agent-name", agent.getAgentName());
            putIfNotBlank(agentMap, "agent-desc", agent.getAgentDesc());
            if (!agentMap.isEmpty()) {
                table.put("agent", agentMap);
            }
        }

        if (config.getModule() != null) {
            Map<String, Object> moduleMap = toYamlModule(config.getModule());
            if (!moduleMap.isEmpty()) {
                table.put("module", moduleMap);
            }
        }

        Map<String, Object> tables = new LinkedHashMap<>();
        tables.put(yamlTableKey(config), table);
        Map<String, Object> configMap = new LinkedHashMap<>();
        configMap.put("tables", tables);
        Map<String, Object> agentConfig = new LinkedHashMap<>();
        agentConfig.put("config", configMap);
        Map<String, Object> agentRoot = new LinkedHashMap<>();
        agentRoot.put("agent", agentConfig);
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("ai", agentRoot);

        DumperOptions options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        options.setDefaultScalarStyle(DumperOptions.ScalarStyle.PLAIN);
        options.setIndent(2);
        options.setIndicatorIndent(2);
        options.setIndentWithIndicator(true);
        options.setWidth(120);
        options.setSplitLines(false);
        Representer representer = new LiteralMultilineRepresenter(options);
        Yaml yaml = new Yaml(representer, options);

        String header = "# L4D2 Mod 工具箱导出的智能体配置（agentId="
                + StringUtils.defaultString(agent == null ? null : agent.getAgentId())
                + "）\n";
        return header + yaml.dump(root);
    }

    private Map<String, Object> toYamlModule(AiAgentConfigTableVO.Module module) {
        Map<String, Object> moduleMap = new LinkedHashMap<>();

        AiAgentConfigTableVO.Module.AiApi aiApi = module.getAiApi();
        if (aiApi != null) {
            Map<String, Object> apiMap = new LinkedHashMap<>();
            putIfNotBlank(apiMap, "base-url", aiApi.getBaseUrl());
            putIfNotBlank(apiMap, "api-key", aiApi.getApiKey());
            putIfNotBlank(apiMap, "completions-path", aiApi.getCompletionsPath());
            putIfNotBlank(apiMap, "embeddings-path", aiApi.getEmbeddingsPath());
            if (!apiMap.isEmpty()) {
                moduleMap.put("ai-api", apiMap);
            }
        }

        AiAgentConfigTableVO.Module.ChatModel chatModel = module.getChatModel();
        if (chatModel != null) {
            Map<String, Object> chatMap = new LinkedHashMap<>();
            putIfNotBlank(chatMap, "model", chatModel.getModel());
            List<Map<String, Object>> toolList = toYamlToolMcpList(chatModel.getToolMcpList());
            if (!toolList.isEmpty()) {
                chatMap.put("tool-mcp-list", toolList);
            }
            List<Map<String, Object>> skillList = toYamlSkillList(chatModel.getSkillList());
            if (!skillList.isEmpty()) {
                chatMap.put("skill-list", skillList);
            }
            if (!chatMap.isEmpty()) {
                moduleMap.put("chat-model", chatMap);
            }
        }

        List<Map<String, Object>> agents = toYamlAgents(module.getAgents());
        if (!agents.isEmpty()) {
            moduleMap.put("agents", agents);
        }
        List<Map<String, Object>> workflows = toYamlWorkflows(module.getAgentWorkflows());
        if (!workflows.isEmpty()) {
            moduleMap.put("agent-workflows", workflows);
        }

        AiAgentConfigTableVO.Module.Runner runner = module.getRunner();
        if (runner != null) {
            Map<String, Object> runnerMap = new LinkedHashMap<>();
            putIfNotBlank(runnerMap, "agent-name", runner.getAgentName());
            if (runner.getPluginNameList() != null && !runner.getPluginNameList().isEmpty()) {
                runnerMap.put("plugin-name-list", new ArrayList<>(runner.getPluginNameList()));
            }
            if (!runnerMap.isEmpty()) {
                moduleMap.put("runner", runnerMap);
            }
        }
        return moduleMap;
    }

    private List<Map<String, Object>> toYamlToolMcpList(List<AiAgentConfigTableVO.Module.ChatModel.ToolMcp> toolList) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (toolList == null) {
            return result;
        }
        for (AiAgentConfigTableVO.Module.ChatModel.ToolMcp tool : toolList) {
            if (tool == null) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            if (tool.getLocal() != null) {
                Map<String, Object> local = new LinkedHashMap<>();
                putIfNotBlank(local, "name", tool.getLocal().getName());
                if (!local.isEmpty()) {
                    item.put("local", local);
                }
            }
            if (tool.getSse() != null) {
                Map<String, Object> sse = new LinkedHashMap<>();
                putIfNotBlank(sse, "name", tool.getSse().getName());
                putIfNotBlank(sse, "base-uri", tool.getSse().getBaseUri());
                putIfNotBlank(sse, "sse-endpoint", tool.getSse().getSseEndpoint());
                if (tool.getSse().getRequestTimeout() != null) {
                    sse.put("request-timeout", tool.getSse().getRequestTimeout());
                }
                if (!sse.isEmpty()) {
                    item.put("sse", sse);
                }
            }
            if (tool.getStreamableHttp() != null) {
                Map<String, Object> http = new LinkedHashMap<>();
                putIfNotBlank(http, "name", tool.getStreamableHttp().getName());
                putIfNotBlank(http, "base-uri", tool.getStreamableHttp().getBaseUri());
                putIfNotBlank(http, "headers", tool.getStreamableHttp().getHeaders());
                if (tool.getStreamableHttp().getRequestTimeout() != null) {
                    http.put("request-timeout", tool.getStreamableHttp().getRequestTimeout());
                }
                if (!http.isEmpty()) {
                    item.put("streamable-http", http);
                }
            }
            if (tool.getStdio() != null) {
                Map<String, Object> stdio = new LinkedHashMap<>();
                putIfNotBlank(stdio, "name", tool.getStdio().getName());
                AiAgentConfigTableVO.Module.ChatModel.ToolMcp.StdioServerParameters.ServerParameters params =
                        tool.getStdio().getServerParameters();
                if (params != null) {
                    Map<String, Object> paramsMap = new LinkedHashMap<>();
                    // 领域模型字段名是 commend（非 command），YAML 绑定也按该名称往返
                    putIfNotBlank(paramsMap, "commend", params.getCommend());
                    if (params.getArgs() != null && !params.getArgs().isEmpty()) {
                        paramsMap.put("args", new ArrayList<>(params.getArgs()));
                    }
                    if (params.getEnv() != null && !params.getEnv().isEmpty()) {
                        Map<String, String> env = new LinkedHashMap<>();
                        for (Map.Entry<String, String> entry : params.getEnv().entrySet()) {
                            if (entry.getKey() != null && entry.getValue() != null) {
                                env.put(entry.getKey(), entry.getValue());
                            }
                        }
                        if (!env.isEmpty()) {
                            paramsMap.put("env", env);
                        }
                    }
                    if (!paramsMap.isEmpty()) {
                        stdio.put("server-parameters", paramsMap);
                    }
                }
                if (tool.getStdio().getRequestTimeout() != null) {
                    stdio.put("request-timeout", tool.getStdio().getRequestTimeout());
                }
                if (!stdio.isEmpty()) {
                    item.put("stdio", stdio);
                }
            }
            if (!item.isEmpty()) {
                result.add(item);
            }
        }
        return result;
    }

    private List<Map<String, Object>> toYamlSkillList(List<AiAgentConfigTableVO.Module.ChatModel.Skill> skillList) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (skillList == null) {
            return result;
        }
        for (AiAgentConfigTableVO.Module.ChatModel.Skill skill : skillList) {
            if (skill == null) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("type", StringUtils.defaultIfBlank(skill.getType(), "directory"));
            putIfNotBlank(item, "path", skill.getPath());
            result.add(item);
        }
        return result;
    }

    private List<Map<String, Object>> toYamlAgents(List<AiAgentConfigTableVO.Module.Agent> agents) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (agents == null) {
            return result;
        }
        for (AiAgentConfigTableVO.Module.Agent agent : agents) {
            if (agent == null) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            putIfNotBlank(item, "name", agent.getName());
            putIfNotBlank(item, "instruction", agent.getInstruction());
            putIfNotBlank(item, "description", agent.getDescription());
            putIfNotBlank(item, "output-key", agent.getOutputKey());
            result.add(item);
        }
        return result;
    }

    private List<Map<String, Object>> toYamlWorkflows(List<AiAgentConfigTableVO.Module.AgentWorkflow> workflows) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (workflows == null) {
            return result;
        }
        for (AiAgentConfigTableVO.Module.AgentWorkflow workflow : workflows) {
            if (workflow == null) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            putIfNotBlank(item, "type", workflow.getType());
            putIfNotBlank(item, "name", workflow.getName());
            putIfNotBlank(item, "description", workflow.getDescription());
            if (workflow.getMaxIterations() != null) {
                item.put("max-iterations", workflow.getMaxIterations());
            }
            if (workflow.getSubAgents() != null && !workflow.getSubAgents().isEmpty()) {
                item.put("sub-agents", new ArrayList<>(workflow.getSubAgents()));
            }
            if (workflow.getConnections() != null) {
                List<Map<String, Object>> connections = new ArrayList<>();
                for (AiAgentConfigTableVO.Module.AgentWorkflowConnection connection : workflow.getConnections()) {
                    if (connection == null) {
                        continue;
                    }
                    Map<String, Object> edge = new LinkedHashMap<>();
                    if (StringUtils.isNotBlank(connection.getFrom())) {
                        edge.put("from", connection.getFrom());
                    }
                    if (StringUtils.isNotBlank(connection.getTo())) {
                        edge.put("to", connection.getTo());
                    }
                    connections.add(edge);
                }
                item.put("connections", connections);
            }
            result.add(item);
        }
        return result;
    }

    private String yamlTableKey(AiAgentConfigTableVO config) {
        String appName = StringUtils.trimToNull(config.getAppName());
        if (appName != null && appName.matches("[A-Za-z0-9_.-]+")) {
            return appName;
        }
        String agentId = config.getAgent() == null ? null : StringUtils.trimToNull(config.getAgent().getAgentId());
        return agentId == null ? "agent" : "agent-" + agentId;
    }

    /** 多行字符串用块标量 |，避免提示词被折成带转义符的单行 */
    private static final class LiteralMultilineRepresenter extends Representer {

        LiteralMultilineRepresenter(DumperOptions options) {
            super(options);
        }

        @Override
        protected Node representScalar(Tag tag, String value, DumperOptions.ScalarStyle style) {
            if (value != null && value.indexOf('\n') >= 0) {
                return super.representScalar(tag, stripLineEndSpaces(value), DumperOptions.ScalarStyle.LITERAL);
            }
            return super.representScalar(tag, value, style);
        }

        /** 行尾空格会导致 SnakeYAML 放弃块标量、把整段提示词折成带转义符的单行；导出前逐行清理行尾空白 */
        private static String stripLineEndSpaces(String value) {
            String normalized = value.replace("\r\n", "\n").replace('\r', '\n');
            String[] lines = normalized.split("\n", -1);
            StringBuilder result = new StringBuilder(normalized.length());
            for (int i = 0; i < lines.length; i++) {
                if (i > 0) {
                    result.append('\n');
                }
                result.append(lines[i].replaceAll("[ \\t]+$", ""));
            }
            return result.toString();
        }
    }

    // ==================== draw 拓扑 JSON ====================

    private String toDrawJson(AiAgentConfigTableVO config) throws IOException {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("schema", DRAW_SCHEMA);
        root.put("version", DRAW_SCHEMA_VERSION);

        AiAgentConfigTableVO.Agent mainAgent = config.getAgent();
        putIfNotBlank(root, "agentId", mainAgent == null ? null : mainAgent.getAgentId());
        putIfNotBlank(root, "agentName", mainAgent == null ? null : mainAgent.getAgentName());
        putIfNotBlank(root, "appName", config.getAppName());

        AiAgentConfigTableVO.Module module = config.getModule();
        List<AiAgentConfigTableVO.Module.Agent> agents = module == null || module.getAgents() == null
                ? List.of() : module.getAgents();
        List<AiAgentConfigTableVO.Module.AgentWorkflow> workflows = module == null || module.getAgentWorkflows() == null
                ? List.of() : module.getAgentWorkflows();

        Map<String, AiAgentConfigTableVO.Module.Agent> agentMap = new LinkedHashMap<>();
        for (AiAgentConfigTableVO.Module.Agent agent : agents) {
            String name = agent == null ? "" : trim(agent.getName());
            if (!name.isEmpty() && !agentMap.containsKey(name)) {
                agentMap.put(name, agent);
            }
        }
        Map<String, AiAgentConfigTableVO.Module.AgentWorkflow> workflowMap = new LinkedHashMap<>();
        for (AiAgentConfigTableVO.Module.AgentWorkflow workflow : workflows) {
            String name = workflow == null ? "" : trim(workflow.getName());
            if (!name.isEmpty() && !workflowMap.containsKey(name)) {
                workflowMap.put(name, workflow);
            }
        }

        AiAgentConfigTableVO.Module.Runner runner = module == null ? null : module.getRunner();
        String runnerName = runner == null ? "" : trim(runner.getAgentName());
        String defaultEntry = defaultEntryName(agents, workflows);
        String entryName = runnerName.isEmpty() ? defaultEntry : runnerName;
        root.put("entry", entryName);

        if (runner != null) {
            ObjectNode runnerNode = root.putObject("runner");
            if (!runnerName.isEmpty()) {
                runnerNode.put("agentName", runnerName);
            }
            if (runner.getPluginNameList() != null && !runner.getPluginNameList().isEmpty()) {
                ArrayNode plugins = runnerNode.putArray("pluginNameList");
                runner.getPluginNameList().forEach(plugins::add);
            }
        }

        ArrayNode nodes = root.putArray("nodes");
        ArrayNode edges = root.putArray("edges");

        ObjectNode entryNode = nodes.addObject();
        entryNode.put("id", "runner");
        entryNode.put("kind", "runner");
        entryNode.put("name", entryName);
        entryNode.put("label", "RUNNER 入口");

        if (!entryName.isEmpty()) {
            appendDrawNode(entryName, "runner", 0, "entry", nodes, edges, agentMap, workflowMap, new ArrayList<>());
        }

        ObjectNode summary = root.putObject("summary");
        summary.put("agentCount", agents.size());
        summary.put("workflowCount", workflows.size());
        summary.put("nodeCount", nodes.size() - 1);
        return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(root) + "\n";
    }

    private String defaultEntryName(List<AiAgentConfigTableVO.Module.Agent> agents,
                                    List<AiAgentConfigTableVO.Module.AgentWorkflow> workflows) {
        if (!workflows.isEmpty()) {
            AiAgentConfigTableVO.Module.AgentWorkflow last = workflows.get(workflows.size() - 1);
            return last == null ? "" : trim(last.getName());
        }
        if (!agents.isEmpty()) {
            AiAgentConfigTableVO.Module.Agent last = agents.get(agents.size() - 1);
            return last == null ? "" : trim(last.getName());
        }
        return "";
    }

    private void appendDrawNode(String rawName,
                                String parentId,
                                int order,
                                String edgeKind,
                                ArrayNode nodes,
                                ArrayNode edges,
                                Map<String, AiAgentConfigTableVO.Module.Agent> agentMap,
                                Map<String, AiAgentConfigTableVO.Module.AgentWorkflow> workflowMap,
                                List<String> ancestors) {
        String name = trim(rawName);
        String nodeId = parentId + "/" + order + ":" + name;

        ObjectNode edge = edges.addObject();
        edge.put("from", parentId);
        edge.put("to", nodeId);
        edge.put("kind", edgeKind);
        edge.put("order", order);

        ObjectNode node = nodes.addObject();
        node.put("id", nodeId);
        node.put("parentId", parentId);
        node.put("kind", "missing");
        node.put("name", name);
        node.put("order", order);

        if (name.isEmpty()) {
            node.put("message", "未填写节点名称");
            return;
        }
        if (ancestors.contains(name)) {
            node.put("kind", "cycle");
            node.put("message", "检测到循环引用");
            return;
        }

        AiAgentConfigTableVO.Module.AgentWorkflow workflow = workflowMap.get(name);
        if (workflow != null) {
            node.put("kind", "workflow");
            node.put("workflowType", workflowTypeKey(workflow.getType()));
            if (StringUtils.isNotBlank(workflow.getDescription())) {
                node.put("description", workflow.getDescription());
            }
            node.put("maxIterations", workflow.getMaxIterations() == null ? 3 : workflow.getMaxIterations());
            List<String> subAgents = workflow.getSubAgents() == null ? List.of() : workflow.getSubAgents();
            ArrayNode subAgentNodes = node.putArray("subAgents");
            for (String subAgent : subAgents) {
                subAgentNodes.add(subAgent == null ? "" : subAgent);
            }
            if (workflow.getConnections() != null) {
                ArrayNode connectionNodes = node.putArray("connections");
                for (AiAgentConfigTableVO.Module.AgentWorkflowConnection connection : workflow.getConnections()) {
                    if (connection == null) {
                        continue;
                    }
                    ObjectNode edgeNode = connectionNodes.addObject();
                    if (StringUtils.isNotBlank(connection.getFrom())) {
                        edgeNode.put("from", connection.getFrom());
                    } else {
                        edgeNode.putNull("from");
                    }
                    if (StringUtils.isNotBlank(connection.getTo())) {
                        edgeNode.put("to", connection.getTo());
                    }
                }
            }

            List<String> nextAncestors = new ArrayList<>(ancestors);
            nextAncestors.add(name);
            for (int i = 0; i < subAgents.size(); i++) {
                appendDrawNode(subAgents.get(i), nodeId, i, "contains", nodes, edges,
                        agentMap, workflowMap, nextAncestors);
            }
            return;
        }

        AiAgentConfigTableVO.Module.Agent agent = agentMap.get(name);
        if (agent != null) {
            node.put("kind", "agent");
            if (StringUtils.isNotBlank(agent.getDescription())) {
                node.put("description", agent.getDescription());
            }
            if (StringUtils.isNotBlank(agent.getOutputKey())) {
                node.put("outputKey", agent.getOutputKey());
            }
            return;
        }

        node.put("message", "引用的节点不存在");
    }

    private String workflowTypeKey(String type) {
        String normalized = type == null ? "" : type.trim().toLowerCase(Locale.ROOT);
        if ("parallel".equals(normalized)) {
            return "parallel";
        }
        if ("loop".equals(normalized)) {
            return "loop";
        }
        return "sequential";
    }

    private void putIfNotBlank(Map<String, Object> target, String key, String value) {
        if (StringUtils.isNotBlank(value)) {
            target.put(key, value);
        }
    }

    private void putIfNotBlank(ObjectNode target, String key, String value) {
        if (StringUtils.isNotBlank(value)) {
            target.put(key, value);
        }
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }
}