package net.kick.bis.infrastructure.adapter.repository;

/*
 * 文件职责：智能体配置仓储的 SQLite 实现，负责 PO ↔ 领域配置记录转换。
 * 所属层：infrastructure / adapter.repository。
 * 关键依赖：AiAgentConfigMapper、AiAgentConfigPO、ObjectMapper。
 * 数据流：AiAgentConfigService → IAiAgentConfigRepository → 本类 → ai_agent_config 表。
 * 结构说明：apiKey 单独落列，config_json 序列化前主动清空 apiKey，读取时再从列回填。
 */

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import net.kick.bis.domain.agent.adapter.repository.IAiAgentConfigRepository;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigRecord;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.infrastructure.dao.mapper.AiAgentConfigMapper;
import net.kick.bis.infrastructure.dao.po.AiAgentConfigPO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 智能体配置仓储的 SQLite 实现。
 */
@Component
public class AiAgentConfigRepositoryImpl implements IAiAgentConfigRepository {

    @Autowired
    private AiAgentConfigMapper aiAgentConfigMapper;

    @Autowired
    private ObjectMapper objectMapper;

    @Override
    public List<AiAgentConfigRecord> findAll() {
        List<AiAgentConfigPO> rows = aiAgentConfigMapper.selectList(
                new QueryWrapper<AiAgentConfigPO>().orderByAsc("agent_id"));
        List<AiAgentConfigRecord> result = new ArrayList<>(rows.size());
        for (AiAgentConfigPO po : rows) {
            AiAgentConfigRecord record = toRecord(po);
            if (record != null) {
                result.add(record);
            }
        }
        return result;
    }

    @Override
    public AiAgentConfigRecord findByAgentId(String agentId) {
        if (agentId == null || agentId.isBlank()) {
            return null;
        }
        AiAgentConfigPO po = aiAgentConfigMapper.selectById(agentId);
        return po == null ? null : toRecord(po);
    }

    @Override
    public List<AiAgentConfigRecord> findByModelProviderId(Long modelProviderId) {
        if (modelProviderId == null) {
            return List.of();
        }
        List<AiAgentConfigPO> rows = aiAgentConfigMapper.selectList(
                new QueryWrapper<AiAgentConfigPO>()
                        .eq("model_provider_id", modelProviderId)
                        .orderByAsc("agent_id"));
        List<AiAgentConfigRecord> result = new ArrayList<>(rows.size());
        for (AiAgentConfigPO po : rows) {
            AiAgentConfigRecord record = toRecord(po);
            if (record != null) {
                result.add(record);
            }
        }
        return result;
    }

    @Override
    public boolean isEmpty() {
        return aiAgentConfigMapper.selectCount(null) == 0;
    }

    @Override
    public void upsert(AiAgentConfigRecord record) {
        if (record == null || record.getConfig() == null) {
            throw new IllegalArgumentException("智能体配置不能为空");
        }
        AiAgentConfigTableVO config = record.getConfig();
        AiAgentConfigTableVO.Agent agent = config.getAgent();
        AiAgentConfigTableVO.Module module = config.getModule();
        AiAgentConfigTableVO.Module.AiApi aiApi = module == null ? null : module.getAiApi();
        AiAgentConfigTableVO.Module.ChatModel chatModel = module == null ? null : module.getChatModel();

        LocalDateTime now = LocalDateTime.now();
        AiAgentConfigPO po = AiAgentConfigPO.builder()
                .agentId(agent == null ? null : agent.getAgentId())
                .agentName(agent == null ? null : agent.getAgentName())
                .agentDesc(agent == null ? null : agent.getAgentDesc())
                .enabled(Boolean.TRUE.equals(config.getIsEnabled()))
                .baseUrl(aiApi == null ? null : aiApi.getBaseUrl())
                // 引用模型配置库时密钥只存主表，智能体表不再保存副本，避免两处不一致
                .apiKey(aiApi == null || aiApi.getModelProviderId() != null ? null : aiApi.getApiKey())
                .completionsPath(aiApi == null ? null : aiApi.getCompletionsPath())
                .embeddingsPath(aiApi == null ? null : aiApi.getEmbeddingsPath())
                .model(chatModel == null ? null : chatModel.getModel())
                .modelProviderId(aiApi == null ? null : aiApi.getModelProviderId())
                .configJson(writeConfigJson(config))
                .revision(record.getRevision() == null ? 1 : record.getRevision())
                .nameOverridden(Boolean.TRUE.equals(record.getNameOverridden()))
                .enabledOverridden(Boolean.TRUE.equals(record.getEnabledOverridden()))
                .mcpOverridden(Boolean.TRUE.equals(record.getMcpOverridden()))
                .skillOverridden(Boolean.TRUE.equals(record.getSkillOverridden()))
                .modelOverridden(Boolean.TRUE.equals(record.getModelOverridden()))
                .workflowOverridden(Boolean.TRUE.equals(record.getWorkflowOverridden()))
                .promptHidden(Boolean.TRUE.equals(record.getPromptHidden()))
                .createTime(now)
                .updateTime(now)
                .deleted(false)
                .build();
        aiAgentConfigMapper.upsert(po);
    }

    @Override
    public boolean deleteByAgentId(String agentId) {
        if (agentId == null || agentId.isBlank()) {
            return false;
        }
        return aiAgentConfigMapper.logicalDelete(agentId, LocalDateTime.now()) > 0;
    }

    /** 把配置序列化为非敏感 JSON；序列化前清空 apiKey，避免密钥进入 config_json */
    private String writeConfigJson(AiAgentConfigTableVO config) {
        try {
            ObjectNode root = objectMapper.valueToTree(config);
            JsonNode module = root.get("module");
            if (module instanceof ObjectNode moduleNode) {
                JsonNode aiApi = moduleNode.get("aiApi");
                if (aiApi instanceof ObjectNode aiApiNode) {
                    aiApiNode.putNull("apiKey");
                    aiApiNode.putNull("modelProviderId");
                }
            }
            return objectMapper.writeValueAsString(root);
        } catch (Exception e) {
            throw new IllegalStateException("序列化智能体配置失败：" + e.getMessage());
        }
    }

    /** PO → 领域配置记录：解析 config_json 并用独立列回填元信息、模型接入与密钥 */
    private AiAgentConfigRecord toRecord(AiAgentConfigPO po) {
        AiAgentConfigTableVO config;
        if (po.getConfigJson() == null || po.getConfigJson().isBlank()) {
            config = new AiAgentConfigTableVO();
        } else {
            try {
                config = objectMapper.readValue(po.getConfigJson(), AiAgentConfigTableVO.class);
            } catch (Exception e) {
                throw new IllegalStateException("解析智能体配置 JSON 失败(" + po.getAgentId() + ")：" + e.getMessage());
            }
        }
        if (config == null) {
            config = new AiAgentConfigTableVO();
        }
        config.setIsEnabled(Boolean.TRUE.equals(po.getEnabled()));

        AiAgentConfigTableVO.Agent agent = config.getAgent();
        if (agent == null) {
            agent = new AiAgentConfigTableVO.Agent();
            config.setAgent(agent);
        }
        agent.setAgentId(po.getAgentId());
        agent.setAgentName(po.getAgentName());
        agent.setAgentDesc(po.getAgentDesc());

        AiAgentConfigTableVO.Module module = config.getModule();
        if (module == null) {
            module = new AiAgentConfigTableVO.Module();
            config.setModule(module);
        }
        AiAgentConfigTableVO.Module.AiApi aiApi = module.getAiApi();
        if (aiApi == null) {
            aiApi = new AiAgentConfigTableVO.Module.AiApi();
            module.setAiApi(aiApi);
        }
        aiApi.setModelProviderId(po.getModelProviderId());
        aiApi.setBaseUrl(po.getBaseUrl());
        aiApi.setApiKey(po.getApiKey());
        aiApi.setCompletionsPath(po.getCompletionsPath());
        aiApi.setEmbeddingsPath(po.getEmbeddingsPath());

        AiAgentConfigTableVO.Module.ChatModel chatModel = module.getChatModel();
        if (chatModel == null) {
            chatModel = new AiAgentConfigTableVO.Module.ChatModel();
            module.setChatModel(chatModel);
        }
        chatModel.setModel(po.getModel());

        return AiAgentConfigRecord.builder()
                .config(config)
                .revision(po.getRevision() == null ? 1 : po.getRevision())
                .nameOverridden(Boolean.TRUE.equals(po.getNameOverridden()))
                .enabledOverridden(Boolean.TRUE.equals(po.getEnabledOverridden()))
                .mcpOverridden(Boolean.TRUE.equals(po.getMcpOverridden()))
                .skillOverridden(Boolean.TRUE.equals(po.getSkillOverridden()))
                .modelOverridden(Boolean.TRUE.equals(po.getModelOverridden()))
                .workflowOverridden(Boolean.TRUE.equals(po.getWorkflowOverridden()))
                .promptHidden(Boolean.TRUE.equals(po.getPromptHidden()))
                .build();
    }
}