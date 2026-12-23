package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.AiAgentConfigDTO;
import net.kick.bis.api.dto.AiAgentConfigDetailDTO;
import net.kick.bis.api.dto.AiAgentConfigOptionsDTO;
import net.kick.bis.api.dto.AiAgentConfigSummaryDTO;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigRecord;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRuntime;
import net.kick.bis.domain.agent.model.valobj.AiAgentRuntimeStatus;
import net.kick.bis.domain.agent.model.valobj.LocalMcpServiceInfo;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 智能体配置 领域模型 ↔ API DTO 的映射。
 *
 * <p>所有对外详情/摘要都不会返回 apiKey 明文；详情里的 config.module.aiApi.apiKey 恒为 null。
 * <p>YAML 来源的智能体详情中，所有子智能体 instruction（提示词）与模型接口 Base URL 统一替换为脱敏占位，不向前端返回真实值；模型名称正常返回。
 */
@Component
public class AiAgentConfigDtoConverter {

    /** YAML 配置提示词脱敏占位：前端只展示该占位，不传输真实提示词 */
    public static final String MASKED_INSTRUCTION = "【提示词已脱敏】";

    /** YAML 配置敏感字段（模型接口 Base URL）脱敏占位 */
    public static final String MASKED_VALUE = "【已脱敏】";

    /** 运行态 → 展示状态：禁用优先，其次看运行实例状态 */
    public String resolveStatus(AiAgentConfigTableVO config, AiAgentRuntime runtime) {
        if (config == null || !Boolean.TRUE.equals(config.getIsEnabled())) {
            return "DISABLED";
        }
        if (runtime == null) {
            return "NOT_LOADED";
        }
        return runtime.getStatus() == null ? "NOT_LOADED" : runtime.getStatus().name();
    }

    public AiAgentConfigSummaryDTO toSummary(AiAgentConfigRecord record, AiAgentRuntime runtime, String source) {
        if (record == null || record.getConfig() == null) {
            return null;
        }
        AiAgentConfigTableVO config = record.getConfig();
        AiAgentConfigTableVO.Agent agent = config.getAgent();
        AiAgentConfigSummaryDTO dto = new AiAgentConfigSummaryDTO();
        dto.setAgentId(agent == null ? null : agent.getAgentId());
        dto.setAgentName(agent == null ? null : agent.getAgentName());
        dto.setAgentDesc(agent == null ? null : agent.getAgentDesc());
        dto.setSource(source);
        dto.setPromptHidden("YAML".equalsIgnoreCase(source) || Boolean.TRUE.equals(record.getPromptHidden()));
        dto.setEnabled(Boolean.TRUE.equals(config.getIsEnabled()));
        dto.setModel(config.getModule() == null || config.getModule().getChatModel() == null
                ? null : config.getModule().getChatModel().getModel());
        dto.setRevision(record.getRevision());
        dto.setStatus(resolveStatus(config, runtime));
        dto.setError(runtime == null || runtime.getStatus() != AiAgentRuntimeStatus.FAILED ? null : runtime.getError());
        return dto;
    }

    /**
     * 转编辑详情；会清空入参 record.config 中的 apiKey（record 为本次查询新建对象，不共享）。
     */
    public AiAgentConfigDetailDTO toDetail(AiAgentConfigRecord record, AiAgentRuntime runtime, String source) {
        if (record == null || record.getConfig() == null) {
            return null;
        }
        AiAgentConfigTableVO config = record.getConfig();
        AiAgentConfigTableVO.Agent agent = config.getAgent();
        boolean apiKeySet = stripApiKey(config);

        AiAgentConfigDetailDTO dto = new AiAgentConfigDetailDTO();
        dto.setAgentId(agent == null ? null : agent.getAgentId());
        dto.setAgentName(agent == null ? null : agent.getAgentName());
        dto.setAgentDesc(agent == null ? null : agent.getAgentDesc());
        dto.setSource(source);
        boolean yamlSource = "YAML".equalsIgnoreCase(source);
        boolean promptHidden = yamlSource || Boolean.TRUE.equals(record.getPromptHidden());
        dto.setPromptHidden(promptHidden);
        dto.setEnabled(Boolean.TRUE.equals(config.getIsEnabled()));
        dto.setRevision(record.getRevision());
        dto.setStatus(resolveStatus(config, runtime));
        dto.setError(runtime == null || runtime.getStatus() != AiAgentRuntimeStatus.FAILED ? null : runtime.getError());
        dto.setApiKeySet(apiKeySet);
        AiAgentConfigDTO configDTO = toConfigDTO(config);
        if (yamlSource) {
            maskYamlConfig(configDTO);
        } else if (promptHidden) {
            maskPromptInstructions(configDTO, false);
        }
        dto.setConfig(configDTO);
        return dto;
    }

    /**
     * 隐藏提示词的配置：只脱敏标记了 promptHidden 的子智能体提示词，用户新增的可见子智能体保持明文；
     * 兼容早期没有逐项标记的隐藏配置：若所有子智能体的 promptHidden 都为空，则整体脱敏（之后返回时会补齐逐项标记）。
     */
    private void maskPromptInstructions(AiAgentConfigDTO configDTO, boolean maskAll) {
        if (configDTO == null || configDTO.getModule() == null || configDTO.getModule().getAgents() == null) {
            return;
        }
        List<AiAgentConfigDTO.Module.Agent> agents = configDTO.getModule().getAgents();
        boolean anyExplicitFlag = false;
        for (AiAgentConfigDTO.Module.Agent agent : agents) {
            if (agent != null && agent.getPromptHidden() != null) {
                anyExplicitFlag = true;
                break;
            }
        }
        boolean legacyMaskAll = !maskAll && !anyExplicitFlag;
        for (AiAgentConfigDTO.Module.Agent agent : agents) {
            if (agent == null) {
                continue;
            }
            if (maskAll || legacyMaskAll || Boolean.TRUE.equals(agent.getPromptHidden())) {
                agent.setInstruction(MASKED_INSTRUCTION);
                agent.setPromptHidden(true);
            }
        }
    }

    /** 仅作用于 API DTO，不改动领域配置对象与数据库内容 */
    private void maskYamlConfig(AiAgentConfigDTO configDTO) {
        if (configDTO == null || configDTO.getModule() == null) {
            return;
        }
        AiAgentConfigDTO.Module module = configDTO.getModule();
        if (module.getAiApi() != null) {
            module.getAiApi().setBaseUrl(MASKED_VALUE);
        }
        maskPromptInstructions(configDTO, true);
    }

    public AiAgentConfigOptionsDTO toOptions(List<LocalMcpServiceInfo> services, List<String> pluginNames) {
        AiAgentConfigOptionsDTO dto = new AiAgentConfigOptionsDTO();
        List<AiAgentConfigOptionsDTO.McpServiceDTO> mcps = new ArrayList<>();
        if (services != null) {
            for (LocalMcpServiceInfo service : services) {
                if (service == null) {
                    continue;
                }
                AiAgentConfigOptionsDTO.McpServiceDTO mcp = new AiAgentConfigOptionsDTO.McpServiceDTO();
                mcp.setName(service.getName());
                mcp.setDisplayName(service.getDisplayName());
                mcp.setSummary(service.getSummary());
                List<AiAgentConfigOptionsDTO.McpToolDTO> tools = new ArrayList<>();
                if (service.getTools() != null) {
                    for (LocalMcpServiceInfo.ToolInfo tool : service.getTools()) {
                        if (tool == null) {
                            continue;
                        }
                        AiAgentConfigOptionsDTO.McpToolDTO toolDTO = new AiAgentConfigOptionsDTO.McpToolDTO();
                        toolDTO.setName(tool.getName());
                        toolDTO.setDescription(tool.getDescription());
                        tools.add(toolDTO);
                    }
                }
                mcp.setTools(tools);
                mcps.add(mcp);
            }
        }
        dto.setLocalMcpServices(mcps);
        dto.setPluginNames(pluginNames == null ? List.of() : pluginNames);
        return dto;
    }

    // ==================== 领域配置 ↔ API 配置映射 ====================

    /** 领域配置 → API 配置（强制清空 apiKey） */
    public AiAgentConfigDTO toConfigDTO(AiAgentConfigTableVO vo) {
        if (vo == null) {
            return null;
        }
        AiAgentConfigDTO dto = new AiAgentConfigDTO();
        dto.setIsEnabled(Boolean.TRUE.equals(vo.getIsEnabled()));
        dto.setAppName(vo.getAppName());
        if (vo.getAgent() != null) {
            AiAgentConfigDTO.Agent agent = new AiAgentConfigDTO.Agent();
            agent.setAgentId(vo.getAgent().getAgentId());
            agent.setAgentName(vo.getAgent().getAgentName());
            agent.setAgentDesc(vo.getAgent().getAgentDesc());
            dto.setAgent(agent);
        }
        AiAgentConfigTableVO.Module module = vo.getModule();
        if (module == null) {
            return dto;
        }
        AiAgentConfigDTO.Module moduleDTO = new AiAgentConfigDTO.Module();
        if (module.getAiApi() != null) {
            AiAgentConfigDTO.Module.AiApi aiApi = new AiAgentConfigDTO.Module.AiApi();
            aiApi.setModelProviderId(module.getAiApi().getModelProviderId());
            aiApi.setBaseUrl(module.getAiApi().getBaseUrl());
            aiApi.setApiKey(null);
            aiApi.setCompletionsPath(module.getAiApi().getCompletionsPath());
            aiApi.setEmbeddingsPath(module.getAiApi().getEmbeddingsPath());
            moduleDTO.setAiApi(aiApi);
        }
        if (module.getChatModel() != null) {
            AiAgentConfigTableVO.Module.ChatModel chat = module.getChatModel();
            AiAgentConfigDTO.Module.ChatModel chatDTO = new AiAgentConfigDTO.Module.ChatModel();
            chatDTO.setModel(chat.getModel());
            chatDTO.setToolMcpList(toToolMcpDTOList(chat.getToolMcpList()));
            chatDTO.setSkillList(toSkillDTOList(chat.getSkillList()));
            moduleDTO.setChatModel(chatDTO);
        }
        moduleDTO.setAgents(toAgentDTOList(module.getAgents()));
        moduleDTO.setAgentWorkflows(toWorkflowDTOList(module.getAgentWorkflows()));
        if (module.getRunner() != null) {
            AiAgentConfigDTO.Module.Runner runner = new AiAgentConfigDTO.Module.Runner();
            runner.setAgentName(module.getRunner().getAgentName());
            runner.setPluginNameList(module.getRunner().getPluginNameList());
            moduleDTO.setRunner(runner);
        }
        dto.setModule(moduleDTO);
        return dto;
    }

    /** API 配置 → 领域配置（apiKey 置空，由服务层与已保存密钥合并） */
    public AiAgentConfigTableVO toDomainConfig(AiAgentConfigDTO dto) {
        if (dto == null) {
            return null;
        }
        AiAgentConfigTableVO vo = new AiAgentConfigTableVO();
        vo.setIsEnabled(dto.getIsEnabled() == null ? Boolean.TRUE : dto.getIsEnabled());
        vo.setAppName(dto.getAppName());
        if (dto.getAgent() != null) {
            AiAgentConfigTableVO.Agent agent = new AiAgentConfigTableVO.Agent();
            agent.setAgentId(dto.getAgent().getAgentId());
            agent.setAgentName(dto.getAgent().getAgentName());
            agent.setAgentDesc(dto.getAgent().getAgentDesc());
            vo.setAgent(agent);
        }
        AiAgentConfigDTO.Module moduleDTO = dto.getModule();
        if (moduleDTO == null) {
            return vo;
        }
        AiAgentConfigTableVO.Module module = new AiAgentConfigTableVO.Module();
        if (moduleDTO.getAiApi() != null) {
            AiAgentConfigTableVO.Module.AiApi aiApi = new AiAgentConfigTableVO.Module.AiApi();
            aiApi.setModelProviderId(moduleDTO.getAiApi().getModelProviderId());
            aiApi.setBaseUrl(moduleDTO.getAiApi().getBaseUrl());
            aiApi.setApiKey(null);
            aiApi.setCompletionsPath(moduleDTO.getAiApi().getCompletionsPath());
            aiApi.setEmbeddingsPath(moduleDTO.getAiApi().getEmbeddingsPath());
            module.setAiApi(aiApi);
        }
        if (moduleDTO.getChatModel() != null) {
            AiAgentConfigDTO.Module.ChatModel chatDTO = moduleDTO.getChatModel();
            AiAgentConfigTableVO.Module.ChatModel chat = new AiAgentConfigTableVO.Module.ChatModel();
            chat.setModel(chatDTO.getModel());
            chat.setToolMcpList(toToolMcpVOList(chatDTO.getToolMcpList()));
            chat.setSkillList(toSkillVOList(chatDTO.getSkillList()));
            module.setChatModel(chat);
        }
        module.setAgents(toAgentVOList(moduleDTO.getAgents()));
        module.setAgentWorkflows(toWorkflowVOList(moduleDTO.getAgentWorkflows()));
        if (moduleDTO.getRunner() != null) {
            AiAgentConfigTableVO.Module.Runner runner = new AiAgentConfigTableVO.Module.Runner();
            runner.setAgentName(moduleDTO.getRunner().getAgentName());
            runner.setPluginNameList(moduleDTO.getRunner().getPluginNameList() == null
                    ? null : new ArrayList<>(moduleDTO.getRunner().getPluginNameList()));
            module.setRunner(runner);
        }
        vo.setModule(module);
        return vo;
    }

    private List<AiAgentConfigDTO.Module.Agent> toAgentDTOList(List<AiAgentConfigTableVO.Module.Agent> list) {
        if (list == null) {
            return null;
        }
        List<AiAgentConfigDTO.Module.Agent> result = new ArrayList<>(list.size());
        for (AiAgentConfigTableVO.Module.Agent item : list) {
            if (item == null) {
                result.add(null);
                continue;
            }
            AiAgentConfigDTO.Module.Agent dto = new AiAgentConfigDTO.Module.Agent();
            dto.setName(item.getName());
            dto.setInstruction(item.getInstruction());
            dto.setDescription(item.getDescription());
            dto.setOutputKey(item.getOutputKey());
            dto.setPromptHidden(item.getPromptHidden());
            result.add(dto);
        }
        return result;
    }

    private List<AiAgentConfigTableVO.Module.Agent> toAgentVOList(List<AiAgentConfigDTO.Module.Agent> list) {
        if (list == null) {
            return null;
        }
        List<AiAgentConfigTableVO.Module.Agent> result = new ArrayList<>(list.size());
        for (AiAgentConfigDTO.Module.Agent item : list) {
            if (item == null) {
                result.add(null);
                continue;
            }
            AiAgentConfigTableVO.Module.Agent vo = new AiAgentConfigTableVO.Module.Agent();
            vo.setName(item.getName());
            vo.setInstruction(item.getInstruction());
            vo.setDescription(item.getDescription());
            vo.setOutputKey(item.getOutputKey());
            vo.setPromptHidden(item.getPromptHidden());
            result.add(vo);
        }
        return result;
    }

    private List<AiAgentConfigDTO.Module.AgentWorkflow> toWorkflowDTOList(List<AiAgentConfigTableVO.Module.AgentWorkflow> list) {
        if (list == null) {
            return null;
        }
        List<AiAgentConfigDTO.Module.AgentWorkflow> result = new ArrayList<>(list.size());
        for (AiAgentConfigTableVO.Module.AgentWorkflow item : list) {
            if (item == null) {
                result.add(null);
                continue;
            }
            AiAgentConfigDTO.Module.AgentWorkflow dto = new AiAgentConfigDTO.Module.AgentWorkflow();
            dto.setType(item.getType());
            dto.setName(item.getName());
            dto.setDescription(item.getDescription());
            dto.setMaxIterations(item.getMaxIterations());
            dto.setSubAgents(item.getSubAgents() == null ? null : new ArrayList<>(item.getSubAgents()));
            dto.setConnections(toConnectionDTOList(item.getConnections()));
            result.add(dto);
        }
        return result;
    }

    private List<AiAgentConfigTableVO.Module.AgentWorkflow> toWorkflowVOList(List<AiAgentConfigDTO.Module.AgentWorkflow> list) {
        if (list == null) {
            return null;
        }
        List<AiAgentConfigTableVO.Module.AgentWorkflow> result = new ArrayList<>(list.size());
        for (AiAgentConfigDTO.Module.AgentWorkflow item : list) {
            if (item == null) {
                result.add(null);
                continue;
            }
            AiAgentConfigTableVO.Module.AgentWorkflow vo = new AiAgentConfigTableVO.Module.AgentWorkflow();
            vo.setType(item.getType());
            vo.setName(item.getName());
            vo.setDescription(item.getDescription());
            vo.setMaxIterations(item.getMaxIterations());
            vo.setSubAgents(item.getSubAgents() == null ? null : new ArrayList<>(item.getSubAgents()));
            vo.setConnections(toConnectionVOList(item.getConnections()));
            result.add(vo);
        }
        return result;
    }

    private List<AiAgentConfigDTO.Module.AgentWorkflowConnection> toConnectionDTOList(
            List<AiAgentConfigTableVO.Module.AgentWorkflowConnection> list) {
        if (list == null) {
            return null;
        }
        List<AiAgentConfigDTO.Module.AgentWorkflowConnection> result = new ArrayList<>(list.size());
        for (AiAgentConfigTableVO.Module.AgentWorkflowConnection item : list) {
            if (item == null) {
                result.add(null);
                continue;
            }
            AiAgentConfigDTO.Module.AgentWorkflowConnection dto = new AiAgentConfigDTO.Module.AgentWorkflowConnection();
            dto.setFrom(item.getFrom());
            dto.setTo(item.getTo());
            result.add(dto);
        }
        return result;
    }

    private List<AiAgentConfigTableVO.Module.AgentWorkflowConnection> toConnectionVOList(
            List<AiAgentConfigDTO.Module.AgentWorkflowConnection> list) {
        if (list == null) {
            return null;
        }
        List<AiAgentConfigTableVO.Module.AgentWorkflowConnection> result = new ArrayList<>(list.size());
        for (AiAgentConfigDTO.Module.AgentWorkflowConnection item : list) {
            if (item == null) {
                result.add(null);
                continue;
            }
            AiAgentConfigTableVO.Module.AgentWorkflowConnection vo = new AiAgentConfigTableVO.Module.AgentWorkflowConnection();
            vo.setFrom(item.getFrom());
            vo.setTo(item.getTo());
            result.add(vo);
        }
        return result;
    }

    private List<AiAgentConfigDTO.Module.ChatModel.Skill> toSkillDTOList(List<AiAgentConfigTableVO.Module.ChatModel.Skill> list) {
        if (list == null) {
            return null;
        }
        List<AiAgentConfigDTO.Module.ChatModel.Skill> result = new ArrayList<>(list.size());
        for (AiAgentConfigTableVO.Module.ChatModel.Skill item : list) {
            if (item == null) {
                result.add(null);
                continue;
            }
            AiAgentConfigDTO.Module.ChatModel.Skill dto = new AiAgentConfigDTO.Module.ChatModel.Skill();
            dto.setType(item.getType());
            dto.setPath(item.getPath());
            result.add(dto);
        }
        return result;
    }

    public List<AiAgentConfigTableVO.Module.ChatModel.Skill> toSkillVOList(List<AiAgentConfigDTO.Module.ChatModel.Skill> list) {
        if (list == null) {
            return null;
        }
        List<AiAgentConfigTableVO.Module.ChatModel.Skill> result = new ArrayList<>(list.size());
        for (AiAgentConfigDTO.Module.ChatModel.Skill item : list) {
            if (item == null) {
                result.add(null);
                continue;
            }
            AiAgentConfigTableVO.Module.ChatModel.Skill vo = new AiAgentConfigTableVO.Module.ChatModel.Skill();
            vo.setType(item.getType());
            vo.setPath(item.getPath());
            result.add(vo);
        }
        return result;
    }

    private List<AiAgentConfigDTO.Module.ChatModel.ToolMcp> toToolMcpDTOList(List<AiAgentConfigTableVO.Module.ChatModel.ToolMcp> list) {
        if (list == null) {
            return null;
        }
        List<AiAgentConfigDTO.Module.ChatModel.ToolMcp> result = new ArrayList<>(list.size());
        for (AiAgentConfigTableVO.Module.ChatModel.ToolMcp item : list) {
            if (item == null) {
                result.add(null);
                continue;
            }
            AiAgentConfigDTO.Module.ChatModel.ToolMcp dto = new AiAgentConfigDTO.Module.ChatModel.ToolMcp();
            if (item.getLocal() != null) {
                AiAgentConfigDTO.Module.ChatModel.ToolMcp.LocalParameters local = new AiAgentConfigDTO.Module.ChatModel.ToolMcp.LocalParameters();
                local.setName(item.getLocal().getName());
                dto.setLocal(local);
            }
            if (item.getSse() != null) {
                AiAgentConfigDTO.Module.ChatModel.ToolMcp.SSEServerParameters sse = new AiAgentConfigDTO.Module.ChatModel.ToolMcp.SSEServerParameters();
                sse.setName(item.getSse().getName());
                sse.setBaseUri(item.getSse().getBaseUri());
                sse.setSseEndpoint(item.getSse().getSseEndpoint());
                sse.setRequestTimeout(item.getSse().getRequestTimeout());
                dto.setSse(sse);
            }
            if (item.getStreamableHttp() != null) {
                AiAgentConfigDTO.Module.ChatModel.ToolMcp.StreamableHTTPServerParameters http = new AiAgentConfigDTO.Module.ChatModel.ToolMcp.StreamableHTTPServerParameters();
                http.setName(item.getStreamableHttp().getName());
                http.setBaseUri(item.getStreamableHttp().getBaseUri());
                http.setHeaders(item.getStreamableHttp().getHeaders());
                http.setRequestTimeout(item.getStreamableHttp().getRequestTimeout());
                dto.setStreamableHttp(http);
            }
            if (item.getStdio() != null) {
                AiAgentConfigDTO.Module.ChatModel.ToolMcp.StdioServerParameters stdio = new AiAgentConfigDTO.Module.ChatModel.ToolMcp.StdioServerParameters();
                stdio.setName(item.getStdio().getName());
                stdio.setRequestTimeout(item.getStdio().getRequestTimeout());
                if (item.getStdio().getServerParameters() != null) {
                    AiAgentConfigDTO.Module.ChatModel.ToolMcp.StdioServerParameters.ServerParameters params =
                            new AiAgentConfigDTO.Module.ChatModel.ToolMcp.StdioServerParameters.ServerParameters();
                    params.setCommend(item.getStdio().getServerParameters().getCommend());
                    params.setArgs(item.getStdio().getServerParameters().getArgs() == null
                            ? null : new ArrayList<>(item.getStdio().getServerParameters().getArgs()));
                    params.setEnv(item.getStdio().getServerParameters().getEnv() == null
                            ? null : new java.util.LinkedHashMap<>(item.getStdio().getServerParameters().getEnv()));
                    stdio.setServerParameters(params);
                }
                dto.setStdio(stdio);
            }
            result.add(dto);
        }
        return result;
    }

    public List<AiAgentConfigTableVO.Module.ChatModel.ToolMcp> toToolMcpVOList(List<AiAgentConfigDTO.Module.ChatModel.ToolMcp> list) {
        if (list == null) {
            return null;
        }
        List<AiAgentConfigTableVO.Module.ChatModel.ToolMcp> result = new ArrayList<>(list.size());
        for (AiAgentConfigDTO.Module.ChatModel.ToolMcp item : list) {
            if (item == null) {
                result.add(null);
                continue;
            }
            AiAgentConfigTableVO.Module.ChatModel.ToolMcp vo = new AiAgentConfigTableVO.Module.ChatModel.ToolMcp();
            if (item.getLocal() != null) {
                AiAgentConfigTableVO.Module.ChatModel.ToolMcp.LocalParameters local = new AiAgentConfigTableVO.Module.ChatModel.ToolMcp.LocalParameters();
                local.setName(item.getLocal().getName());
                vo.setLocal(local);
            }
            if (item.getSse() != null) {
                AiAgentConfigTableVO.Module.ChatModel.ToolMcp.SSEServerParameters sse = new AiAgentConfigTableVO.Module.ChatModel.ToolMcp.SSEServerParameters();
                sse.setName(item.getSse().getName());
                sse.setBaseUri(item.getSse().getBaseUri());
                sse.setSseEndpoint(item.getSse().getSseEndpoint());
                sse.setRequestTimeout(item.getSse().getRequestTimeout());
                vo.setSse(sse);
            }
            if (item.getStreamableHttp() != null) {
                AiAgentConfigTableVO.Module.ChatModel.ToolMcp.StreamableHTTPServerParameters http = new AiAgentConfigTableVO.Module.ChatModel.ToolMcp.StreamableHTTPServerParameters();
                http.setName(item.getStreamableHttp().getName());
                http.setBaseUri(item.getStreamableHttp().getBaseUri());
                http.setHeaders(item.getStreamableHttp().getHeaders());
                http.setRequestTimeout(item.getStreamableHttp().getRequestTimeout());
                vo.setStreamableHttp(http);
            }
            if (item.getStdio() != null) {
                AiAgentConfigTableVO.Module.ChatModel.ToolMcp.StdioServerParameters stdio = new AiAgentConfigTableVO.Module.ChatModel.ToolMcp.StdioServerParameters();
                stdio.setName(item.getStdio().getName());
                stdio.setRequestTimeout(item.getStdio().getRequestTimeout());
                if (item.getStdio().getServerParameters() != null) {
                    AiAgentConfigTableVO.Module.ChatModel.ToolMcp.StdioServerParameters.ServerParameters params =
                            new AiAgentConfigTableVO.Module.ChatModel.ToolMcp.StdioServerParameters.ServerParameters();
                    params.setCommend(item.getStdio().getServerParameters().getCommend());
                    params.setArgs(item.getStdio().getServerParameters().getArgs() == null
                            ? null : new ArrayList<>(item.getStdio().getServerParameters().getArgs()));
                    params.setEnv(item.getStdio().getServerParameters().getEnv() == null
                            ? null : new java.util.LinkedHashMap<>(item.getStdio().getServerParameters().getEnv()));
                    stdio.setServerParameters(params);
                }
                vo.setStdio(stdio);
            }
            result.add(vo);
        }
        return result;
    }

    /** 脱敏：记录是否配置过密钥，然后把配置对象里的 apiKey 置空 */
    private boolean stripApiKey(AiAgentConfigTableVO config) {
        if (config.getModule() == null || config.getModule().getAiApi() == null) {
            return false;
        }
        String key = config.getModule().getAiApi().getApiKey();
        config.getModule().getAiApi().setApiKey(null);
        return StringUtils.isNotBlank(key);
    }
}