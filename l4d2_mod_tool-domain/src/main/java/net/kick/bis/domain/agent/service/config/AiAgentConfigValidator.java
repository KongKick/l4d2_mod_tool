package net.kick.bis.domain.agent.service.config;

/*
 * 文件职责：智能体配置静态校验器——在装配前拦截必填项缺失、引用不存在、格式非法等问题。
 * 所属领域：agent。
 * 关键依赖：ApplicationContext（校验本地 MCP Bean 与插件 Bean 是否存在）、AgentTypeEnum。
 * 被谁调用：AiAgentConfigServiceImpl 的保存/应用流程。
 * 数据来源/去向：纯内存校验，不落盘、不联网。
 * 结构说明：校验失败统一抛 IllegalArgumentException（全局异常处理器映射为 0002）。
 */

import com.google.adk.plugins.BasePlugin;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.types.enums.AgentTypeEnum;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 智能体配置静态校验器。
 */
@Component
public class AiAgentConfigValidator {

    /** agentId 同时用作数据库主键和对外标识，限制为常见 URL/Bean 安全字符 */
    private static final Pattern AGENT_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");

    @Autowired
    private ApplicationContext applicationContext;

    /**
     * 校验配置完整性；失败时一次性汇总全部错误抛出。
     *
     * @param config        待校验配置（apiKey 已合并为最终生效值）
     * @param effectiveKey  本次保存后实际生效的 API Key（用于判断是否为空，不写入错误信息）
     * @throws IllegalArgumentException 存在任一校验错误
     */
    public void validate(AiAgentConfigTableVO config, String effectiveKey) {
        List<String> errors = new ArrayList<>();
        if (config == null) {
            throw new IllegalArgumentException("配置校验失败：配置不能为空");
        }
        AiAgentConfigTableVO.Agent agent = config.getAgent();
        if (agent == null) {
            errors.add("缺少智能体基础信息");
        } else {
            if (StringUtils.isBlank(agent.getAgentId()) || !AGENT_ID_PATTERN.matcher(agent.getAgentId().trim()).matches()) {
                errors.add("agentId 只能包含字母、数字、下划线或短横线，长度 1~64");
            }
            if (StringUtils.isBlank(agent.getAgentName())) {
                errors.add("智能体名称不能为空");
            }
        }

        AiAgentConfigTableVO.Module module = config.getModule();
        if (module == null) {
            errors.add("缺少模块配置");
            throw new IllegalArgumentException("配置校验失败：" + String.join("；", errors));
        }

        AiAgentConfigTableVO.Module.AiApi aiApi = module.getAiApi();
        if (aiApi == null) {
            errors.add("缺少模型接口配置");
        } else {
            validateUrl(aiApi.getBaseUrl(), "模型接口 Base URL", errors);
            // 禁用状态的配置允许暂不填密钥；重新启用时保存会再次校验
            if (Boolean.TRUE.equals(config.getIsEnabled()) && StringUtils.isBlank(effectiveKey)) {
                errors.add("API Key 不能为空");
            }
            if (StringUtils.isBlank(aiApi.getCompletionsPath())) {
                errors.add("completions 路径不能为空");
            }
        }

        AiAgentConfigTableVO.Module.ChatModel chatModel = module.getChatModel();
        if (chatModel == null) {
            errors.add("缺少会话模型配置");
        } else {
            if (StringUtils.isBlank(chatModel.getModel())) {
                errors.add("模型名称不能为空");
            }
            validateTools(chatModel.getToolMcpList(), errors);
            validateSkills(chatModel.getSkillList(), errors);
        }

        Set<String> agentNames = new HashSet<>();
        List<AiAgentConfigTableVO.Module.Agent> agents = module.getAgents();
        if (agents == null || agents.isEmpty()) {
            errors.add("至少需要配置一个子智能体");
        } else {
            for (int i = 0; i < agents.size(); i++) {
                AiAgentConfigTableVO.Module.Agent item = agents.get(i);
                String prefix = "第 " + (i + 1) + " 个子智能体";
                if (item == null) {
                    errors.add(prefix + "不能为空");
                    continue;
                }
                String name = StringUtils.trimToEmpty(item.getName());
                if (StringUtils.isBlank(name)) {
                    errors.add(prefix + "名称不能为空");
                } else if (!agentNames.add(name)) {
                    errors.add("子智能体名称重复：" + name);
                }
                if (StringUtils.isBlank(item.getInstruction())) {
                    errors.add(prefix + "系统提示词不能为空");
                }
            }
        }

        Set<String> workflowNames = validateWorkflows(module.getAgentWorkflows(), agentNames, errors);
        validateRunner(module.getRunner(), agentNames, workflowNames, errors);

        if (!errors.isEmpty()) {
            throw new IllegalArgumentException("配置校验失败：" + String.join("；", errors));
        }
    }

    private void validateUrl(String value, String label, List<String> errors) {
        if (StringUtils.isBlank(value)) {
            errors.add(label + "不能为空");
            return;
        }
        String trimmed = value.trim();
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            errors.add(label + "必须以 http:// 或 https:// 开头");
        }
    }

    private void validateTools(List<AiAgentConfigTableVO.Module.ChatModel.ToolMcp> tools, List<String> errors) {
        if (tools == null) {
            return;
        }
        for (int i = 0; i < tools.size(); i++) {
            AiAgentConfigTableVO.Module.ChatModel.ToolMcp tool = tools.get(i);
            String prefix = "第 " + (i + 1) + " 个 MCP 工具";
            if (tool == null) {
                errors.add(prefix + "配置为空");
                continue;
            }
            int kinds = 0;
            if (tool.getLocal() != null) {
                kinds++;
                String name = tool.getLocal().getName();
                if (StringUtils.isBlank(name)) {
                    errors.add(prefix + "缺少本地服务名");
                } else if (!applicationContext.containsBean(name.trim())) {
                    errors.add("内置 MCP 工具不存在：" + name);
                }
            }
            if (tool.getSse() != null) {
                kinds++;
                validateUrl(tool.getSse().getBaseUri(), prefix + " SSE 地址", errors);
            }
            if (tool.getStreamableHttp() != null) {
                kinds++;
                validateUrl(tool.getStreamableHttp().getBaseUri(), prefix + " Streamable HTTP 地址", errors);
            }
            if (tool.getStdio() != null) {
                kinds++;
                if (tool.getStdio().getServerParameters() == null
                        || StringUtils.isBlank(tool.getStdio().getServerParameters().getCommend())) {
                    errors.add(prefix + " stdio 启动命令不能为空");
                }
            }
            if (kinds != 1) {
                errors.add(prefix + "必须且只能配置 local / sse / stdio / streamableHttp 其中一种");
            }
        }
    }

    private void validateSkills(List<AiAgentConfigTableVO.Module.ChatModel.Skill> skills, List<String> errors) {
        if (skills == null) {
            return;
        }
        for (int i = 0; i < skills.size(); i++) {
            AiAgentConfigTableVO.Module.ChatModel.Skill skill = skills.get(i);
            String prefix = "第 " + (i + 1) + " 个技能";
            if (skill == null) {
                errors.add(prefix + "配置为空");
                continue;
            }
            String type = StringUtils.defaultIfBlank(skill.getType(), "directory").trim();
            if (!"directory".equalsIgnoreCase(type) && !"resource".equalsIgnoreCase(type)) {
                errors.add(prefix + "类型只能是 directory 或 resource");
            }
            if (StringUtils.isBlank(skill.getPath())) {
                errors.add(prefix + "路径不能为空");
            }
        }
    }

    private Set<String> validateWorkflows(List<AiAgentConfigTableVO.Module.AgentWorkflow> workflows,
                                          Set<String> agentNames, List<String> errors) {
        Set<String> allWorkflowNames = new HashSet<>();
        if (workflows == null) {
            return allWorkflowNames;
        }
        for (AiAgentConfigTableVO.Module.AgentWorkflow workflow : workflows) {
            if (workflow == null) {
                continue;
            }
            String name = StringUtils.trimToEmpty(workflow.getName());
            if (StringUtils.isNotBlank(name)) {
                allWorkflowNames.add(name);
            }
        }

        // 装配时按工作流列表顺序逐个构建并注册到 agentGroup，
        // 因此 subAgents 可以引用子智能体或“排在当前工作流之前”的其它工作流（嵌套编排）。
        Set<String> declaredWorkflowNames = new HashSet<>();
        Set<String> availableRefNames = new HashSet<>(agentNames);
        for (int i = 0; i < workflows.size(); i++) {
            AiAgentConfigTableVO.Module.AgentWorkflow workflow = workflows.get(i);
            String prefix = "第 " + (i + 1) + " 个工作流";
            if (workflow == null) {
                errors.add(prefix + "配置为空");
                continue;
            }
            if (AgentTypeEnum.fromType(workflow.getType()) == null) {
                errors.add(prefix + "类型只能是 loop、sequential 或 parallel");
            }
            String name = StringUtils.trimToEmpty(workflow.getName());
            if (StringUtils.isBlank(name)) {
                errors.add(prefix + "名称不能为空");
            } else if (!declaredWorkflowNames.add(name)) {
                errors.add("工作流名称重复：" + name);
            }
            List<String> subAgents = workflow.getSubAgents();
            if (subAgents == null || subAgents.isEmpty()) {
                errors.add(prefix + "至少需要一个子智能体或子工作流");
            } else {
                for (String subAgent : subAgents) {
                    if (StringUtils.isBlank(subAgent)) {
                        errors.add(prefix + "子节点名称不能为空");
                        continue;
                    }
                    String refName = subAgent.trim();
                    if (!availableRefNames.contains(refName)) {
                        if (allWorkflowNames.contains(refName)) {
                            errors.add(prefix + "引用了后定义的工作流（被引用的工作流必须排在当前工作流之前）：" + refName);
                        } else {
                            errors.add(prefix + "引用了不存在的子智能体或工作流：" + subAgent);
                        }
                    }
                }
            }
            if (StringUtils.isNotBlank(name)) {
                availableRefNames.add(name);
            }
            if (workflow.getMaxIterations() != null && workflow.getMaxIterations() <= 0) {
                errors.add(prefix + "最大步数必须大于 0");
            }
        }
        return allWorkflowNames;
    }

    private void validateRunner(AiAgentConfigTableVO.Module.Runner runner,
                                Set<String> agentNames, Set<String> workflowNames, List<String> errors) {
        if (runner == null) {
            return;
        }
        if (StringUtils.isNotBlank(runner.getAgentName())
                && !agentNames.contains(runner.getAgentName().trim())
                && !workflowNames.contains(runner.getAgentName().trim())) {
            errors.add("入口智能体或工作流不存在：" + runner.getAgentName());
        }
        List<String> pluginNames = runner.getPluginNameList();
        if (pluginNames == null) {
            return;
        }
        Set<String> availablePlugins = new HashSet<>(Arrays.asList(
                applicationContext.getBeanNamesForType(BasePlugin.class)));
        for (String pluginName : pluginNames) {
            if (StringUtils.isBlank(pluginName) || !availablePlugins.contains(pluginName.trim())) {
                errors.add("插件不存在：" + pluginName);
            }
        }
    }
}