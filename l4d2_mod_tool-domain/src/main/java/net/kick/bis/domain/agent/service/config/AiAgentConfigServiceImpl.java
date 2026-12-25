package net.kick.bis.domain.agent.service.config;

/*
 * 文件职责：智能体配置管理实现——配置校验、密钥合并、装配、落库与运行态原子替换。
 * 所属领域：agent。
 * 关键依赖：IAiAgentConfigRepository、AiAgentConfigValidator、IArmoryService、AgentRuntimeRegistry。
 * 被谁调用：AiAgentConfigController、AiAgentAutoConfig。
 * 数据来源/去向：ai_agent_config 表 ↔ 本服务 ↔ 运行态注册表（内存）。
 * 结构说明：按 agentId 串行保存/应用；只有装配成功后才落库并替换运行态，失败时旧配置与旧运行实例保持不变。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.adapter.repository.IAiAgentConfigRepository;
import net.kick.bis.domain.agent.adapter.repository.IAiModelProviderRepository;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigCustomUpdate;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigRecord;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRegisterVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRuntime;
import net.kick.bis.domain.agent.model.valobj.AiAgentWorkflowApplyResult;
import net.kick.bis.domain.agent.model.valobj.AiAgentWorkflowPlan;
import net.kick.bis.domain.agent.model.valobj.AiModelProvider;
import net.kick.bis.domain.agent.service.IAiAgentConfigService;
import net.kick.bis.domain.agent.service.IArmoryService;
import net.kick.bis.domain.agent.service.runtime.AgentRuntimeRegistry;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;

/**
 * 智能体配置管理实现。
 */
@Slf4j
@Service
public class AiAgentConfigServiceImpl implements IAiAgentConfigService {

    private static final Pattern AGENT_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");
    private static final int MAX_ERROR_LENGTH = 500;
    /** AI 编排方案的防护上限：避免一次工具调用写入超大配置或配置过长的循环 */
    private static final int MAX_PLAN_AGENTS = 50;
    private static final int MAX_PLAN_WORKFLOWS = 30;
    private static final int MAX_PLAN_SUB_AGENTS = 20;
    private static final int MAX_PLAN_LOOP_ITERATIONS = 20;
    private static final int MAX_PLAN_NODE_NAME_LENGTH = 64;
    /** 与前端/转换器一致的提示词脱敏占位：保存时由服务端用来源真实提示词替换 */
    private static final String MASKED_INSTRUCTION = "【提示词已脱敏】";

    @Autowired
    private IAiAgentConfigRepository configRepository;

    @Autowired
    private IAiModelProviderRepository modelProviderRepository;

    @Autowired
    private AiAgentConfigValidator configValidator;

    @Autowired
    private IArmoryService armoryService;

    @Autowired
    private AgentRuntimeRegistry runtimeRegistry;

    /** 每个 agentId 一把锁：保存/应用串行，避免两个请求同时装配同一智能体 */
    private final Map<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    /** YAML 文件中声明的智能体 ID 集合：基础配置只读，但展示名称、启用状态、MCP 与技能可自定义 */
    private final Set<String> yamlAgentIds = ConcurrentHashMap.newKeySet();

    @Override
    public void bootstrap(Map<String, AiAgentConfigTableVO> seedTables) {
        rememberYamlAgentIds(seedTables);
        try {
            if (seedTables != null && !seedTables.isEmpty()) {
                int changed = syncYamlSeeds(seedTables);
                if (changed > 0) {
                    log.info("已从 YAML 同步 {} 条智能体配置（保留前端改过的展示名称、启用状态、模型接入、MCP 与技能）", changed);
                }
            }
        } catch (Exception e) {
            log.error("同步 AI 智能体 YAML 配置失败：{}", describeError(e));
        }
        applyAllOnStartup();
    }

    @Override
    public List<AiAgentConfigRecord> listConfigs() {
        return configRepository.findAll();
    }

    @Override
    public AiAgentConfigRecord getConfig(String agentId) {
        AiAgentConfigRecord record = configRepository.findByAgentId(agentId);
        if (record != null) {
            resolveModelBinding(record);
        }
        return record;
    }

    @Override
    public AiAgentRuntime getRuntime(String agentId) {
        return runtimeRegistry.get(agentId);
    }

    @Override
    public boolean isYamlConfigured(String agentId) {
        return agentId != null && yamlAgentIds.contains(agentId.trim());
    }

    /** 记录 YAML 中声明的智能体 ID（配置表为空时会导入种子，非空时仍视为 YAML 来源、只读） */
    private void rememberYamlAgentIds(Map<String, AiAgentConfigTableVO> seedTables) {
        yamlAgentIds.clear();
        if (seedTables == null || seedTables.isEmpty()) {
            return;
        }
        for (Map.Entry<String, AiAgentConfigTableVO> entry : seedTables.entrySet()) {
            AiAgentConfigTableVO config = entry.getValue();
            String agentId = config != null && config.getAgent() != null && StringUtils.isNotBlank(config.getAgent().getAgentId())
                    ? config.getAgent().getAgentId() : entry.getKey();
            if (StringUtils.isNotBlank(agentId)) {
                yamlAgentIds.add(agentId.trim());
            }
        }
    }

    @Override
    public AiAgentConfigRecord saveAndApply(String agentId, AiAgentConfigTableVO submittedConfig,
                                            String newApiKey, Boolean clearApiKey, Integer expectedRevision) {
        return saveAndApply(agentId, submittedConfig, newApiKey, clearApiKey, expectedRevision, null);
    }

    @Override
    public AiAgentConfigRecord saveAndApply(String agentId, AiAgentConfigTableVO submittedConfig,
                                            String newApiKey, Boolean clearApiKey, Integer expectedRevision,
                                            String inheritFromAgentId) {
        validateAgentId(agentId);
        if (isYamlConfigured(agentId)) {
            throw new IllegalArgumentException("该智能体由 YAML 文件配置，除展示名称、启用状态、模型接入、MCP 与技能外，其余配置只读");
        }
        if (submittedConfig == null) {
            throw new IllegalArgumentException("配置不能为空");
        }
        if (submittedConfig.getAgent() == null) {
            throw new IllegalArgumentException("缺少智能体基础信息");
        }
        AiAgentConfigTableVO.Module submittedModule = submittedConfig.getModule();
        if (submittedModule != null && submittedModule.getChatModel() != null) {
            normalizeAndValidateCustomSkills(submittedModule.getChatModel().getSkillList());
        }
        ReentrantLock lock = lockFor(agentId);
        lock.lock();
        try {
            AiAgentConfigRecord existing = configRepository.findByAgentId(agentId);
            int currentRevision = existing == null || existing.getRevision() == null ? 0 : existing.getRevision();
            if (expectedRevision != null && expectedRevision != currentRevision) {
                throw new IllegalArgumentException("配置已被其他操作修改（当前版本 " + currentRevision
                        + "），请刷新后重试");
            }

            // 统一以路径中的 agentId 为准，避免请求体与 URL 不一致
            submittedConfig.getAgent().setAgentId(agentId);
            if (submittedConfig.getIsEnabled() == null) {
                submittedConfig.setIsEnabled(Boolean.TRUE);
            }
            if (StringUtils.isBlank(submittedConfig.getAppName())) {
                // ADK App.Builder 要求合法标识符（仅字母、数字、下划线），不能使用带连字符的旧格式 agent-<id>
                submittedConfig.setAppName("agent_" + agentId);
            }
            if (submittedConfig.getModule() == null) {
                throw new IllegalArgumentException("缺少模块配置");
            }
            AiAgentConfigTableVO.Module.AiApi aiApi = submittedConfig.getModule().getAiApi();
            if (aiApi == null) {
                throw new IllegalArgumentException("缺少模型接口配置");
            }

            // 隐藏提示词的继承：前端只提交脱敏占位，真实提示词由服务端按来源配置回填，不能经由接口暴露
            boolean promptHidden = false;
            if (existing == null && StringUtils.isNotBlank(inheritFromAgentId)) {
                String sourceId = inheritFromAgentId.trim();
                if (sourceId.equals(agentId)) {
                    throw new IllegalArgumentException("不能从正在创建的智能体自身继承提示词");
                }
                AiAgentConfigRecord source = configRepository.findByAgentId(sourceId);
                if (source == null || source.getConfig() == null) {
                    throw new IllegalArgumentException("继承的智能体不存在：" + sourceId);
                }
                inheritMaskedInstructions(source.getConfig(), submittedConfig, "继承");
                promptHidden = isYamlConfigured(sourceId) || Boolean.TRUE.equals(source.getPromptHidden());
            } else if (existing != null && Boolean.TRUE.equals(existing.getPromptHidden())) {
                inheritMaskedInstructions(existing.getConfig(), submittedConfig, "保留");
                promptHidden = true;
            }

            String effectiveKey;
            Long submittedProviderId = aiApi.getModelProviderId();
            if (submittedProviderId != null) {
                AiModelProvider provider = requireProvider(submittedProviderId);
                AiAgentConfigTableVO.Module.ChatModel chatModel = submittedConfig.getModule().getChatModel();
                String modelName = chatModel == null ? null : StringUtils.trimToNull(chatModel.getModel());
                if (modelName == null) {
                    throw new IllegalArgumentException("模型名称不能为空");
                }
                if (provider.getModels() == null || !provider.getModels().contains(modelName)) {
                    throw new IllegalArgumentException("模型供应商「" + provider.getName() + "」中不存在模型：" + modelName);
                }
                chatModel.setModel(modelName);
                aiApi.setModelProviderId(provider.getId());
                aiApi.setBaseUrl(provider.getBaseUrl());
                aiApi.setCompletionsPath(provider.getCompletionsPath());
                aiApi.setEmbeddingsPath(provider.getEmbeddingsPath());
                effectiveKey = provider.getApiKey();
                aiApi.setApiKey(effectiveKey);
            } else {
                String existingKey = existing == null ? null : extractApiKey(existing.getConfig());
                if (Boolean.TRUE.equals(clearApiKey)) {
                    effectiveKey = null;
                } else if (StringUtils.isNotBlank(newApiKey)) {
                    effectiveKey = newApiKey.trim();
                } else {
                    effectiveKey = existingKey;
                }
                aiApi.setApiKey(effectiveKey);
            }

            configValidator.validate(submittedConfig, effectiveKey);

            int nextRevision = currentRevision + 1;
            boolean enabled = Boolean.TRUE.equals(submittedConfig.getIsEnabled());
            AiAgentRegisterVO assembled = null;
            if (enabled) {
                try {
                    assembled = armoryService.assembleAgent(submittedConfig);
                } catch (Exception e) {
                    throw new IllegalArgumentException("配置装配失败：" + describeError(e));
                }
            }

            AiAgentConfigRecord record = AiAgentConfigRecord.builder()
                    .config(submittedConfig)
                    .revision(nextRevision)
                    .promptHidden(promptHidden)
                    .build();
            // 装配成功后才落库：校验或装配失败时数据库保持原配置
            configRepository.upsert(record);

            if (enabled && assembled != null) {
                runtimeRegistry.put(AiAgentRuntime.ready(assembled, nextRevision));
                log.info("智能体配置已保存并应用：agentId={}, revision={}, model={}",
                        agentId, nextRevision, submittedConfig.getModule().getChatModel() == null
                                ? null : submittedConfig.getModule().getChatModel().getModel());
            } else {
                runtimeRegistry.remove(agentId);
                log.info("智能体配置已保存并禁用：agentId={}, revision={}", agentId, nextRevision);
            }
            return record;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public AiAgentConfigRecord applySaved(String agentId) {
        validateAgentId(agentId);
        ReentrantLock lock = lockFor(agentId);
        lock.lock();
        try {
            AiAgentConfigRecord record = configRepository.findByAgentId(agentId);
            if (record == null || record.getConfig() == null) {
                throw new IllegalArgumentException("智能体配置不存在：" + agentId);
            }
            resolveModelBinding(record);
            int revision = record.getRevision() == null ? 1 : record.getRevision();
            AiAgentConfigTableVO config = record.getConfig();
            if (!Boolean.TRUE.equals(config.getIsEnabled())) {
                runtimeRegistry.remove(agentId);
                return record;
            }
            String apiKey = extractApiKey(config);
            try {
                configValidator.validate(config, apiKey);
                AiAgentRegisterVO register = armoryService.assembleAgent(config);
                runtimeRegistry.put(AiAgentRuntime.ready(register, revision));
                log.info("智能体配置重新应用成功：agentId={}, revision={}", agentId, revision);
            } catch (Exception e) {
                String error = describeError(e);
                // 已有可用运行实例时保留旧实例，避免一次应用失败把正在使用的助手弄挂
                if (runtimeRegistry.getReady(agentId) == null) {
                    runtimeRegistry.put(AiAgentRuntime.failed(agentId, revision, error));
                }
                log.error("智能体配置应用失败：agentId={}, revision={}, error={}", agentId, revision, error);
                throw new IllegalArgumentException("配置装配失败：" + error);
            }
            return record;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public AiAgentConfigRecord setEnabled(String agentId, Boolean enabled, Integer expectedRevision) {
        validateAgentId(agentId);
        if (enabled == null) {
            throw new IllegalArgumentException("enabled 不能为空");
        }
        ReentrantLock lock = lockFor(agentId);
        lock.lock();
        try {
            AiAgentConfigRecord record = configRepository.findByAgentId(agentId);
            if (record == null || record.getConfig() == null) {
                throw new IllegalArgumentException("智能体配置不存在：" + agentId);
            }
            resolveModelBinding(record);
            int currentRevision = record.getRevision() == null ? 0 : record.getRevision();
            if (expectedRevision != null && expectedRevision != currentRevision) {
                throw new IllegalArgumentException("配置已被其他操作修改（当前版本 " + currentRevision
                        + "），请刷新后重试");
            }
            AiAgentConfigTableVO config = record.getConfig();
            boolean currentEnabled = Boolean.TRUE.equals(config.getIsEnabled());
            if (currentEnabled == enabled) {
                return record;
            }
            config.setIsEnabled(enabled);
            record.setEnabledOverridden(true);

            AiAgentRegisterVO assembled = null;
            if (enabled) {
                String apiKey = extractApiKey(config);
                try {
                    configValidator.validate(config, apiKey);
                    assembled = armoryService.assembleAgent(config);
                } catch (Exception e) {
                    throw new IllegalArgumentException("配置装配失败：" + describeError(e));
                }
            }

            int nextRevision = currentRevision + 1;
            record.setRevision(nextRevision);
            configRepository.upsert(record);
            if (enabled && assembled != null) {
                runtimeRegistry.put(AiAgentRuntime.ready(assembled, nextRevision));
            } else {
                runtimeRegistry.remove(agentId);
            }
            log.info("智能体启用状态已切换：agentId={}, enabled={}, revision={}", agentId, enabled, nextRevision);
            return record;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public AiAgentConfigRecord rename(String agentId, String agentName, Integer expectedRevision) {
        validateAgentId(agentId);
        if (StringUtils.isBlank(agentName)) {
            throw new IllegalArgumentException("智能体名称不能为空");
        }
        String nextName = agentName.trim();
        ReentrantLock lock = lockFor(agentId);
        lock.lock();
        try {
            AiAgentConfigRecord record = configRepository.findByAgentId(agentId);
            if (record == null || record.getConfig() == null || record.getConfig().getAgent() == null) {
                throw new IllegalArgumentException("智能体配置不存在：" + agentId);
            }
            resolveModelBinding(record);
            int currentRevision = record.getRevision() == null ? 0 : record.getRevision();
            if (expectedRevision != null && expectedRevision != currentRevision) {
                throw new IllegalArgumentException("配置已被其他操作修改（当前版本 " + currentRevision
                        + "），请刷新后重试");
            }
            AiAgentConfigTableVO.Agent agent = record.getConfig().getAgent();
            if (nextName.equals(agent.getAgentName())) {
                return record;
            }
            // agentId 始终沿用路径参数与已保存配置，不允许通过改名称接口变更
            agent.setAgentId(agentId);
            agent.setAgentName(nextName);
            record.setNameOverridden(true);

            int nextRevision = currentRevision + 1;
            record.setRevision(nextRevision);
            configRepository.upsert(record);

            // 只替换运行登记对象中的名称，复用原 Runner（会话已持久化到 SQLite，不再持有内存会话映射），避免不必要的重新装配
            AiAgentRuntime runtime = runtimeRegistry.get(agentId);
            if (runtime != null && runtime.getRegister() != null) {
                AiAgentRegisterVO oldRegister = runtime.getRegister();
                AiAgentRegisterVO renamedRegister = AiAgentRegisterVO.builder()
                        .appName(oldRegister.getAppName())
                        .agentId(oldRegister.getAgentId())
                        .agentName(nextName)
                        .agentDesc(oldRegister.getAgentDesc())
                        .runner(oldRegister.getRunner())
                        .build();
                runtimeRegistry.put(AiAgentRuntime.builder()
                        .agentId(runtime.getAgentId())
                        .revision(nextRevision)
                        .register(renamedRegister)
                        .status(runtime.getStatus())
                        .error(runtime.getError())
                        .loadedAt(runtime.getLoadedAt())
                        .build());
            }
            log.info("智能体名称已更新：agentId={}, revision={}", agentId, nextRevision);
            return record;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public AiAgentConfigRecord updateCustomConfig(String agentId, AiAgentConfigCustomUpdate update) {
        validateAgentId(agentId);
        if (!isYamlConfigured(agentId)) {
            throw new IllegalArgumentException("仅 YAML 配置的智能体支持保存自定义项");
        }
        if (update == null) {
            throw new IllegalArgumentException("自定义项请求不能为空");
        }
        ReentrantLock lock = lockFor(agentId);
        lock.lock();
        try {
            AiAgentConfigRecord record = configRepository.findByAgentId(agentId);
            if (record == null || record.getConfig() == null || record.getConfig().getAgent() == null) {
                throw new IllegalArgumentException("智能体配置不存在：" + agentId);
            }
            resolveModelBinding(record);
            int currentRevision = record.getRevision() == null ? 0 : record.getRevision();
            if (update.getExpectedRevision() != null && update.getExpectedRevision() != currentRevision) {
                throw new IllegalArgumentException("配置已被其他操作修改（当前版本 " + currentRevision
                        + "），请刷新后重试");
            }
            if (update.getSkillList() != null) {
                normalizeAndValidateCustomSkills(update.getSkillList());
            }
            AiAgentConfigTableVO config = record.getConfig();
            if (config.getModule() == null) {
                config.setModule(new AiAgentConfigTableVO.Module());
            }
            AiAgentConfigTableVO.Module module = config.getModule();
            AiAgentConfigTableVO.Module.AiApi aiApi = module.getAiApi();
            if (aiApi == null) {
                aiApi = new AiAgentConfigTableVO.Module.AiApi();
                module.setAiApi(aiApi);
            }
            AiAgentConfigTableVO.Module.ChatModel chatModel = module.getChatModel();
            if (chatModel == null) {
                chatModel = new AiAgentConfigTableVO.Module.ChatModel();
                module.setChatModel(chatModel);
            }

            boolean changed = false;
            boolean nameOverridden = Boolean.TRUE.equals(record.getNameOverridden());
            boolean mcpOverridden = Boolean.TRUE.equals(record.getMcpOverridden());
            boolean skillOverridden = Boolean.TRUE.equals(record.getSkillOverridden());
            boolean modelOverridden = Boolean.TRUE.equals(record.getModelOverridden());

            if (StringUtils.isNotBlank(update.getAgentName())) {
                String nextName = update.getAgentName().trim();
                AiAgentConfigTableVO.Agent agent = config.getAgent();
                if (!Objects.equals(nextName, agent.getAgentName())) {
                    agent.setAgentId(agentId);
                    agent.setAgentName(nextName);
                    nameOverridden = true;
                    changed = true;
                }
            }

            // 模型接入：支持“从模型供应商库选择”与“手动填写”两种模式
            boolean providerHandled = false;
            boolean clearModelProvider = Boolean.TRUE.equals(update.getClearModelProvider());
            Long nextProviderId = update.getModelProviderId();
            if (clearModelProvider) {
                if (aiApi.getModelProviderId() != null) {
                    aiApi.setModelProviderId(null);
                    // 绑定模型库时密钥只有主表有，解除绑定后必须由用户重新输入，避免把主表密钥偷偷落回智能体
                    aiApi.setApiKey(null);
                    modelOverridden = true;
                    changed = true;
                }
            } else if (nextProviderId != null) {
                String targetModel = StringUtils.trimToNull(update.getModel());
                if (targetModel == null) {
                    targetModel = StringUtils.trimToNull(chatModel.getModel());
                }
                if (targetModel == null) {
                    throw new IllegalArgumentException("模型名称不能为空");
                }
                AiModelProvider provider = requireProvider(nextProviderId);
                if (provider.getModels() == null || !provider.getModels().contains(targetModel)) {
                    throw new IllegalArgumentException("模型供应商「" + provider.getName() + "」中不存在模型：" + targetModel);
                }
                boolean providerChanged = !Objects.equals(aiApi.getModelProviderId(), nextProviderId)
                        || !Objects.equals(chatModel.getModel(), targetModel)
                        || !Objects.equals(aiApi.getBaseUrl(), provider.getBaseUrl())
                        || !Objects.equals(aiApi.getApiKey(), provider.getApiKey())
                        || !Objects.equals(aiApi.getCompletionsPath(), provider.getCompletionsPath())
                        || !Objects.equals(aiApi.getEmbeddingsPath(), provider.getEmbeddingsPath());
                aiApi.setModelProviderId(nextProviderId);
                chatModel.setModel(targetModel);
                aiApi.setBaseUrl(provider.getBaseUrl());
                aiApi.setApiKey(provider.getApiKey());
                aiApi.setCompletionsPath(provider.getCompletionsPath());
                aiApi.setEmbeddingsPath(provider.getEmbeddingsPath());
                if (providerChanged) {
                    modelOverridden = true;
                    changed = true;
                }
                providerHandled = true;
            } else if (aiApi.getModelProviderId() != null) {
                // 已绑定模型库但请求没有显式清除：只允许在同一主表内切换模型，其余手动字段不生效
                String requestedModel = StringUtils.trimToNull(update.getModel());
                if (requestedModel != null && !Objects.equals(requestedModel, chatModel.getModel())) {
                    Long currentProviderId = aiApi.getModelProviderId();
                    AiModelProvider provider = requireProvider(currentProviderId);
                    if (provider.getModels() == null || !provider.getModels().contains(requestedModel)) {
                        throw new IllegalArgumentException("模型供应商「" + provider.getName() + "」中不存在模型：" + requestedModel);
                    }
                    chatModel.setModel(requestedModel);
                    aiApi.setBaseUrl(provider.getBaseUrl());
                    aiApi.setApiKey(provider.getApiKey());
                    aiApi.setCompletionsPath(provider.getCompletionsPath());
                    aiApi.setEmbeddingsPath(provider.getEmbeddingsPath());
                    modelOverridden = true;
                    changed = true;
                }
                providerHandled = true;
            }

            // 手动填写 / YAML 旧覆盖逻辑（绑定模型库时跳过，避免绕过主表覆盖 URL/Key/路径）
            if (!providerHandled) {
                if (update.getBaseUrl() != null && !Objects.equals(update.getBaseUrl(), aiApi.getBaseUrl())) {
                    aiApi.setBaseUrl(update.getBaseUrl());
                    modelOverridden = true;
                    changed = true;
                }
                if (update.getCompletionsPath() != null
                        && !Objects.equals(update.getCompletionsPath(), aiApi.getCompletionsPath())) {
                    aiApi.setCompletionsPath(update.getCompletionsPath());
                    modelOverridden = true;
                    changed = true;
                }
                if (update.getEmbeddingsPath() != null
                        && !Objects.equals(update.getEmbeddingsPath(), aiApi.getEmbeddingsPath())) {
                    aiApi.setEmbeddingsPath(update.getEmbeddingsPath());
                    modelOverridden = true;
                    changed = true;
                }
                if (update.getModel() != null && !Objects.equals(update.getModel(), chatModel.getModel())) {
                    chatModel.setModel(update.getModel());
                    modelOverridden = true;
                    changed = true;
                }
                if (Boolean.TRUE.equals(update.getClearApiKey())) {
                    if (aiApi.getApiKey() != null) {
                        aiApi.setApiKey(null);
                        modelOverridden = true;
                        changed = true;
                    }
                } else if (StringUtils.isNotBlank(update.getApiKey())) {
                    String nextKey = update.getApiKey().trim();
                    if (!Objects.equals(nextKey, aiApi.getApiKey())) {
                        aiApi.setApiKey(nextKey);
                        modelOverridden = true;
                        changed = true;
                    }
                }
            }

            if (update.getToolMcpList() != null
                    && !sameListIgnoringEmpty(update.getToolMcpList(), chatModel.getToolMcpList())) {
                chatModel.setToolMcpList(new ArrayList<>(update.getToolMcpList()));
                mcpOverridden = true;
                changed = true;
            }
            if (update.getSkillList() != null
                    && !sameListIgnoringEmpty(update.getSkillList(), chatModel.getSkillList())) {
                chatModel.setSkillList(new ArrayList<>(update.getSkillList()));
                skillOverridden = true;
                changed = true;
            }
            if (!changed) {
                return record;
            }

            String apiKey = extractApiKey(config);
            configValidator.validate(config, apiKey);
            boolean enabled = Boolean.TRUE.equals(config.getIsEnabled());
            AiAgentRegisterVO assembled = null;
            if (enabled) {
                try {
                    assembled = armoryService.assembleAgent(config);
                } catch (Exception e) {
                    throw new IllegalArgumentException("配置装配失败：" + describeError(e));
                }
            }

            int nextRevision = currentRevision + 1;
            record.setRevision(nextRevision);
            record.setNameOverridden(nameOverridden);
            record.setMcpOverridden(mcpOverridden);
            record.setSkillOverridden(skillOverridden);
            record.setModelOverridden(modelOverridden);
            configRepository.upsert(record);
            if (enabled && assembled != null) {
                runtimeRegistry.put(AiAgentRuntime.ready(assembled, nextRevision));
            } else {
                runtimeRegistry.remove(agentId);
            }
            log.info("YAML 智能体自定义项已更新：agentId={}, revision={}, modelOverridden={}, mcpOverridden={}, skillOverridden={}",
                    agentId, nextRevision, modelOverridden, mcpOverridden, skillOverridden);
            return record;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public AiAgentWorkflowApplyResult applyWorkflowPlan(String agentId, AiAgentWorkflowPlan plan) {
        validateAgentId(agentId);
        if (plan == null) {
            throw new IllegalArgumentException("工作流编排方案不能为空");
        }
        if (plan.getAgents() == null || plan.getAgents().isEmpty()) {
            throw new IllegalArgumentException("工作流编排方案至少需要一个子智能体");
        }
        ReentrantLock lock = lockFor(agentId);
        lock.lock();
        try {
            AiAgentConfigRecord record = configRepository.findByAgentId(agentId);
            if (record == null || record.getConfig() == null || record.getConfig().getAgent() == null) {
                throw new IllegalArgumentException("智能体配置不存在：" + agentId);
            }
            resolveModelBinding(record);
            int currentRevision = record.getRevision() == null ? 0 : record.getRevision();
            if (plan.getExpectedRevision() != null && !Objects.equals(plan.getExpectedRevision(), currentRevision)) {
                throw new IllegalArgumentException("配置已被其他操作修改（当前版本 " + currentRevision
                        + "），请先重新调用 getMyWorkflow 获取最新编排后再试");
            }
            AiAgentConfigTableVO config = record.getConfig();
            AiAgentConfigTableVO.Module module = config.getModule();
            if (module == null) {
                throw new IllegalArgumentException("智能体配置缺少模块配置，无法保存工作流编排");
            }

            boolean recordPromptHidden = Boolean.TRUE.equals(record.getPromptHidden());
            Map<String, AiAgentConfigTableVO.Module.Agent> existingByName = indexAgentsByName(module.getAgents());
            List<AiAgentConfigTableVO.Module.Agent> nextAgents = normalizePlanAgents(
                    plan.getAgents(), existingByName, recordPromptHidden);
            List<AiAgentConfigTableVO.Module.AgentWorkflow> nextWorkflows = normalizePlanWorkflows(plan.getWorkflows());
            validatePlanGuardrails(nextAgents, nextWorkflows);
            String entry = resolvePlanEntry(plan.getEntry(), module.getRunner(), nextAgents, nextWorkflows);

            AiAgentConfigTableVO.Module.Runner runner = module.getRunner() == null
                    ? new AiAgentConfigTableVO.Module.Runner() : module.getRunner();
            runner.setAgentName(entry);
            module.setRunner(runner);
            module.setAgents(nextAgents);
            module.setAgentWorkflows(nextWorkflows);

            String effectiveKey = extractApiKey(config);
            // 校验/装配失败时直接抛出：此时尚未 upsert 或替换 runtimeRegistry，旧配置与旧实例不受影响
            configValidator.validate(config, effectiveKey);
            boolean enabled = Boolean.TRUE.equals(config.getIsEnabled());
            AiAgentRegisterVO assembled = null;
            if (enabled) {
                try {
                    assembled = armoryService.assembleAgent(config);
                } catch (Exception e) {
                    throw new IllegalArgumentException("工作流装配失败：" + describeError(e));
                }
            }

            boolean yaml = isYamlConfigured(agentId);
            boolean workflowOverridden = Boolean.TRUE.equals(record.getWorkflowOverridden()) || (yaml && !plan.isDryRun());
            String source = yaml ? "YAML" : "CUSTOM";
            if (plan.isDryRun()) {
                return AiAgentWorkflowApplyResult.builder()
                        .agentId(agentId)
                        .source(source)
                        .dryRun(true)
                        .applied(false)
                        .previousRevision(currentRevision)
                        .revision(currentRevision)
                        .entry(entry)
                        .agentCount(nextAgents.size())
                        .workflowCount(nextWorkflows.size())
                        .workflowOverridden(Boolean.TRUE.equals(record.getWorkflowOverridden()))
                        .message("编排方案校验与装配预览通过（尚未保存，传 dryRun=false 后应用）")
                        .build();
            }

            int nextRevision = currentRevision + 1;
            if (yaml) {
                record.setWorkflowOverridden(true);
            }
            record.setRevision(nextRevision);
            // 装配成功后才落库：校验或装配失败时数据库保持原配置
            configRepository.upsert(record);
            if (enabled && assembled != null) {
                runtimeRegistry.put(AiAgentRuntime.ready(assembled, nextRevision));
            } else {
                runtimeRegistry.remove(agentId);
            }
            log.info("AI 工作流编排已应用：agentId={}, revision={}, entry={}, agents={}, workflows={}, source={}",
                    agentId, nextRevision, entry, nextAgents.size(), nextWorkflows.size(), source);
            return AiAgentWorkflowApplyResult.builder()
                    .agentId(agentId)
                    .source(source)
                    .dryRun(false)
                    .applied(true)
                    .previousRevision(currentRevision)
                    .revision(nextRevision)
                    .entry(entry)
                    .agentCount(nextAgents.size())
                    .workflowCount(nextWorkflows.size())
                    .workflowOverridden(workflowOverridden)
                    .message(enabled
                            ? "新工作流已保存并替换运行实例，将在下一轮对话生效（当前轮仍使用旧运行实例）"
                            : "新工作流已保存；该智能体当前处于禁用状态，启用后生效")
                    .build();
        } finally {
            lock.unlock();
        }
    }

    /** 按名称索引已有子智能体（trim 后作为 key，忽略空项） */
    private Map<String, AiAgentConfigTableVO.Module.Agent> indexAgentsByName(
            List<AiAgentConfigTableVO.Module.Agent> agents) {
        Map<String, AiAgentConfigTableVO.Module.Agent> result = new HashMap<>();
        if (agents == null) {
            return result;
        }
        for (AiAgentConfigTableVO.Module.Agent agent : agents) {
            if (agent == null) {
                continue;
            }
            String name = StringUtils.trimToNull(agent.getName());
            if (name != null) {
                result.putIfAbsent(name, agent);
            }
        }
        return result;
    }

    /**
     * 规范化编排方案中的子智能体：同名者省略 instruction/description/outputKey 时沿用原值，
     * 显式传入空字符串 outputKey/description 可清空；新子智能体必须提供 instruction。
     */
    private List<AiAgentConfigTableVO.Module.Agent> normalizePlanAgents(
            List<AiAgentConfigTableVO.Module.Agent> planAgents,
            Map<String, AiAgentConfigTableVO.Module.Agent> existingByName,
            boolean recordPromptHidden) {
        List<AiAgentConfigTableVO.Module.Agent> result = new ArrayList<>();
        for (int i = 0; i < planAgents.size(); i++) {
            AiAgentConfigTableVO.Module.Agent item = planAgents.get(i);
            if (item == null) {
                throw new IllegalArgumentException("第 " + (i + 1) + " 个子智能体配置不能为空");
            }
            String name = StringUtils.trimToNull(item.getName());
            if (name == null) {
                throw new IllegalArgumentException("第 " + (i + 1) + " 个子智能体缺少名称 name");
            }
            AiAgentConfigTableVO.Module.Agent existing = existingByName.get(name);
            String instruction = StringUtils.trimToNull(item.getInstruction());
            boolean inheritedInstruction = false;
            if (instruction == null && existing != null && StringUtils.isNotBlank(existing.getInstruction())) {
                instruction = existing.getInstruction();
                inheritedInstruction = true;
            }
            if (instruction == null) {
                throw new IllegalArgumentException("子智能体「" + name + "」缺少系统提示词 instruction"
                        + (existing == null ? "（新增子智能体必须提供 instruction）" : ""));
            }
            String description = item.getDescription() == null
                    ? (existing == null ? null : existing.getDescription())
                    : StringUtils.trimToNull(item.getDescription());
            String outputKey = item.getOutputKey() == null
                    ? (existing == null ? null : existing.getOutputKey())
                    : StringUtils.trimToNull(item.getOutputKey());
            Boolean promptHidden = inheritedInstruction
                    ? (existing.getPromptHidden() == null ? recordPromptHidden : existing.getPromptHidden())
                    : Boolean.FALSE;

            AiAgentConfigTableVO.Module.Agent next = new AiAgentConfigTableVO.Module.Agent();
            next.setName(name);
            next.setInstruction(instruction);
            next.setDescription(description);
            next.setOutputKey(outputKey);
            next.setPromptHidden(promptHidden);
            result.add(next);
        }
        return result;
    }

    /** 规范化编排方案中的工作流：去空白、默认最大步数 3、connections 不开放（按 subAgents 顺序隐式连接） */
    private List<AiAgentConfigTableVO.Module.AgentWorkflow> normalizePlanWorkflows(
            List<AiAgentConfigTableVO.Module.AgentWorkflow> planWorkflows) {
        List<AiAgentConfigTableVO.Module.AgentWorkflow> result = new ArrayList<>();
        if (planWorkflows == null) {
            return result;
        }
        for (int i = 0; i < planWorkflows.size(); i++) {
            AiAgentConfigTableVO.Module.AgentWorkflow item = planWorkflows.get(i);
            if (item == null) {
                throw new IllegalArgumentException("第 " + (i + 1) + " 个工作流配置不能为空");
            }
            AiAgentConfigTableVO.Module.AgentWorkflow next = new AiAgentConfigTableVO.Module.AgentWorkflow();
            next.setType(StringUtils.trimToNull(item.getType()) == null ? null : item.getType().trim().toLowerCase());
            next.setName(StringUtils.trimToNull(item.getName()));
            next.setDescription(StringUtils.trimToNull(item.getDescription()));
            next.setMaxIterations(item.getMaxIterations() == null ? 3 : item.getMaxIterations());
            if (item.getSubAgents() == null) {
                next.setSubAgents(null);
            } else {
                List<String> subAgents = new ArrayList<>(item.getSubAgents().size());
                for (String subAgent : item.getSubAgents()) {
                    subAgents.add(StringUtils.trimToNull(subAgent));
                }
                next.setSubAgents(subAgents);
            }
            next.setConnections(null);
            result.add(next);
        }
        return result;
    }

    /** 编排规模与名称约束：防止一次工具调用写入过大配置、死循环步数或名称互相覆盖 */
    private void validatePlanGuardrails(List<AiAgentConfigTableVO.Module.Agent> agents,
                                        List<AiAgentConfigTableVO.Module.AgentWorkflow> workflows) {
        if (agents.size() > MAX_PLAN_AGENTS) {
            throw new IllegalArgumentException("子智能体数量不能超过 " + MAX_PLAN_AGENTS + " 个");
        }
        if (workflows.size() > MAX_PLAN_WORKFLOWS) {
            throw new IllegalArgumentException("工作流数量不能超过 " + MAX_PLAN_WORKFLOWS + " 个");
        }
        Set<String> names = new HashSet<>();
        for (AiAgentConfigTableVO.Module.Agent agent : agents) {
            String name = agent.getName();
            if (name.length() > MAX_PLAN_NODE_NAME_LENGTH) {
                throw new IllegalArgumentException("子智能体名称不能超过 " + MAX_PLAN_NODE_NAME_LENGTH + " 个字符：" + name);
            }
            if (!names.add(name)) {
                throw new IllegalArgumentException("子智能体名称重复：" + name);
            }
        }
        for (AiAgentConfigTableVO.Module.AgentWorkflow workflow : workflows) {
            String name = StringUtils.trimToNull(workflow.getName());
            if (name == null) {
                throw new IllegalArgumentException("工作流名称不能为空");
            }
            if (name.length() > MAX_PLAN_NODE_NAME_LENGTH) {
                throw new IllegalArgumentException("工作流名称不能超过 " + MAX_PLAN_NODE_NAME_LENGTH + " 个字符：" + name);
            }
            if (!names.add(name)) {
                throw new IllegalArgumentException("工作流名称与已有子智能体或工作流重复：" + name);
            }
            Integer maxIterations = workflow.getMaxIterations();
            if (maxIterations == null || maxIterations < 1 || maxIterations > MAX_PLAN_LOOP_ITERATIONS) {
                throw new IllegalArgumentException("工作流「" + name + "」的 maxIterations 必须在 1~"
                        + MAX_PLAN_LOOP_ITERATIONS + " 之间");
            }
            List<String> subAgents = workflow.getSubAgents();
            if (subAgents != null && subAgents.size() > MAX_PLAN_SUB_AGENTS) {
                throw new IllegalArgumentException("工作流「" + name + "」的子节点数量不能超过 " + MAX_PLAN_SUB_AGENTS + " 个");
            }
        }
    }

    /**
     * 解析最终入口：显式 entry 优先；否则沿用仍然存在的旧入口；再否则取最后声明的 workflow / 第一个 agent。
     * 入口是否存在最终由 AiAgentConfigValidator 统一校验。
     */
    private String resolvePlanEntry(String planEntry,
                                    AiAgentConfigTableVO.Module.Runner currentRunner,
                                    List<AiAgentConfigTableVO.Module.Agent> agents,
                                    List<AiAgentConfigTableVO.Module.AgentWorkflow> workflows) {
        Set<String> available = new HashSet<>();
        for (AiAgentConfigTableVO.Module.Agent agent : agents) {
            available.add(agent.getName());
        }
        for (AiAgentConfigTableVO.Module.AgentWorkflow workflow : workflows) {
            if (workflow.getName() != null) {
                available.add(workflow.getName());
            }
        }
        String entry = StringUtils.trimToNull(planEntry);
        if (entry == null && currentRunner != null) {
            String current = StringUtils.trimToNull(currentRunner.getAgentName());
            if (current != null && available.contains(current)) {
                entry = current;
            }
        }
        if (entry == null && !workflows.isEmpty()) {
            entry = workflows.get(workflows.size() - 1).getName();
        }
        if (entry == null) {
            entry = agents.get(0).getName();
        }
        return entry;
    }

    @Override
    public boolean deleteCustom(String agentId, Integer expectedRevision) {
        validateAgentId(agentId);
        if (isYamlConfigured(agentId)) {
            throw new IllegalArgumentException("该智能体由 YAML 文件配置，不能删除；如需移除请修改 YAML 配置文件");
        }
        ReentrantLock lock = lockFor(agentId);
        lock.lock();
        try {
            AiAgentConfigRecord existing = configRepository.findByAgentId(agentId);
            if (existing == null || existing.getConfig() == null) {
                throw new IllegalArgumentException("智能体配置不存在：" + agentId);
            }
            int currentRevision = existing.getRevision() == null ? 0 : existing.getRevision();
            if (expectedRevision != null && expectedRevision != currentRevision) {
                throw new IllegalArgumentException("配置已被其他操作修改（当前版本 " + currentRevision
                        + "），请刷新后重试");
            }
            if (!configRepository.deleteByAgentId(agentId)) {
                throw new IllegalArgumentException("智能体配置不存在：" + agentId);
            }
            AiAgentRuntime removed = runtimeRegistry.remove(agentId);
            log.info("自定义智能体已删除：agentId={}, revision={}, runtimeReleased={}",
                    agentId, currentRevision, removed != null);
            return true;
        } finally {
            lock.unlock();
        }
    }

    @Override
    public List<String> reapplyByModelProvider(Long modelProviderId) {
        List<String> warnings = new ArrayList<>();
        if (modelProviderId == null) {
            return warnings;
        }
        List<AiAgentConfigRecord> records = configRepository.findByModelProviderId(modelProviderId);
        if (records == null || records.isEmpty()) {
            return warnings;
        }
        for (AiAgentConfigRecord record : records) {
            if (record == null || record.getConfig() == null || record.getConfig().getAgent() == null) {
                continue;
            }
            AiAgentConfigTableVO config = record.getConfig();
            String agentId = StringUtils.trimToNull(config.getAgent().getAgentId());
            if (agentId == null || !Boolean.TRUE.equals(config.getIsEnabled())) {
                continue;
            }
            try {
                applySaved(agentId);
            } catch (Exception e) {
                String agentName = StringUtils.trimToNull(config.getAgent().getAgentName());
                String label = agentName == null ? agentId : agentId + " " + agentName;
                warnings.add(label + "：" + describeError(e));
                log.warn("模型供应商变更后重新应用智能体失败：providerId={}, agentId={}, error={}",
                        modelProviderId, agentId, describeError(e));
            }
        }
        return warnings;
    }

    /** 把模型库引用（主表 URL / Key / 路径 + 子表模型名）解析到配置中；手动模式原样返回 */
    private void resolveModelBinding(AiAgentConfigRecord record) {
        if (record == null || record.getConfig() == null) {
            return;
        }
        AiAgentConfigTableVO config = record.getConfig();
        AiAgentConfigTableVO.Module module = config.getModule();
        AiAgentConfigTableVO.Module.AiApi aiApi = module == null ? null : module.getAiApi();
        if (aiApi == null || aiApi.getModelProviderId() == null) {
            return;
        }
        AiModelProvider provider = requireProvider(aiApi.getModelProviderId());
        AiAgentConfigTableVO.Module.ChatModel chatModel = module.getChatModel();
        String modelName = chatModel == null ? null : StringUtils.trimToNull(chatModel.getModel());
        if (modelName == null || provider.getModels() == null || !provider.getModels().contains(modelName)) {
            throw new IllegalArgumentException("模型供应商「" + provider.getName() + "」中不存在模型："
                    + (modelName == null ? "（未指定）" : modelName));
        }
        chatModel.setModel(modelName);
        aiApi.setBaseUrl(provider.getBaseUrl());
        aiApi.setApiKey(provider.getApiKey());
        aiApi.setCompletionsPath(provider.getCompletionsPath());
        aiApi.setEmbeddingsPath(provider.getEmbeddingsPath());
    }

    private AiModelProvider requireProvider(Long providerId) {
        if (providerId == null) {
            throw new IllegalArgumentException("模型供应商 ID 不能为空");
        }
        AiModelProvider provider = modelProviderRepository.findById(providerId);
        if (provider == null) {
            throw new IllegalArgumentException("引用的模型供应商不存在：" + providerId);
        }
        return provider;
    }

    /** 启动时逐个应用数据库配置：单个失败只记录 FAILED 运行态，不向上抛出 */
    private void applyAllOnStartup() {
        List<AiAgentConfigRecord> records;
        try {
            records = configRepository.findAll();
        } catch (Exception e) {
            log.error("读取 AI 智能体配置失败，跳过启动装配：{}", describeError(e));
            return;
        }
        for (AiAgentConfigRecord record : records) {
            if (record == null || record.getConfig() == null || record.getConfig().getAgent() == null) {
                continue;
            }
            String agentId = record.getConfig().getAgent().getAgentId();
            if (StringUtils.isBlank(agentId)) {
                continue;
            }
            int revision = record.getRevision() == null ? 1 : record.getRevision();
            ReentrantLock lock = lockFor(agentId);
            lock.lock();
            try {
                AiAgentConfigTableVO config = record.getConfig();
                if (!Boolean.TRUE.equals(config.getIsEnabled())) {
                    runtimeRegistry.remove(agentId);
                    continue;
                }
                resolveModelBinding(record);
                configValidator.validate(config, extractApiKey(config));
                AiAgentRegisterVO register = armoryService.assembleAgent(config);
                runtimeRegistry.put(AiAgentRuntime.ready(register, revision));
                log.info("启动装配智能体成功：agentId={}, revision={}", agentId, revision);
            } catch (Exception e) {
                String error = describeError(e);
                runtimeRegistry.put(AiAgentRuntime.failed(agentId, revision, error));
                log.error("启动装配智能体失败：agentId={}, revision={}, error={}", agentId, revision, error);
            } finally {
                lock.unlock();
            }
        }
    }

    /**
     * 启动时把 YAML 中的智能体配置同步到数据库：
     * 首次出现则导入（revision=1）；已存在则用最新 YAML 覆盖配置内容（appName、描述、模型接入、提示词、工作流等），
     * 但保留用户在前端修改过的展示名称、启用状态、模型接入、MCP 列表、技能列表，
     * 以及已标记 workflowOverridden 的子智能体/工作流/入口编排（含 AI 工具自主编排）。
     * 内容有变化时 revision+1，便于前端识别热更新。
     */
    private int syncYamlSeeds(Map<String, AiAgentConfigTableVO> seedTables) {
        int changed = 0;
        for (Map.Entry<String, AiAgentConfigTableVO> entry : seedTables.entrySet()) {
            try {
                AiAgentConfigTableVO config = entry.getValue();
                if (config == null || config.getAgent() == null) {
                    continue;
                }
                if (StringUtils.isBlank(config.getAgent().getAgentId())) {
                    config.getAgent().setAgentId(entry.getKey());
                }
                String agentId = config.getAgent().getAgentId();
                if (StringUtils.isBlank(agentId) || !AGENT_ID_PATTERN.matcher(agentId.trim()).matches()) {
                    log.warn("YAML 配置 {} 的 agentId 非法，跳过同步", entry.getKey());
                    continue;
                }
                agentId = agentId.trim();
                config.getAgent().setAgentId(agentId);
                if (config.getIsEnabled() == null) {
                    config.setIsEnabled(Boolean.TRUE);
                }

                ReentrantLock lock = lockFor(agentId);
                lock.lock();
                try {
                    AiAgentConfigRecord existing = configRepository.findByAgentId(agentId);
                    if (existing == null) {
                        configRepository.upsert(AiAgentConfigRecord.builder()
                                .config(config)
                                .revision(1)
                                .nameOverridden(false)
                                .enabledOverridden(false)
                                .mcpOverridden(false)
                                .skillOverridden(false)
                                .modelOverridden(false)
                                .workflowOverridden(false)
                                .build());
                        log.info("AI 智能体 YAML 配置首次导入：agentId={}", agentId);
                        changed++;
                        continue;
                    }

                    boolean keepName = Boolean.TRUE.equals(existing.getNameOverridden());
                    boolean keepEnabled = Boolean.TRUE.equals(existing.getEnabledOverridden());
                    boolean keepMcp = Boolean.TRUE.equals(existing.getMcpOverridden());
                    boolean keepSkill = Boolean.TRUE.equals(existing.getSkillOverridden());
                    boolean keepModel = Boolean.TRUE.equals(existing.getModelOverridden());
                    boolean keepWorkflow = Boolean.TRUE.equals(existing.getWorkflowOverridden());
                    resolveModelBinding(existing);
                    AiAgentConfigTableVO existingConfig = existing.getConfig();
                    if (keepName && existingConfig != null && existingConfig.getAgent() != null
                            && StringUtils.isNotBlank(existingConfig.getAgent().getAgentName())) {
                        config.getAgent().setAgentName(existingConfig.getAgent().getAgentName());
                    }
                    if (keepEnabled && existingConfig != null && existingConfig.getIsEnabled() != null) {
                        config.setIsEnabled(existingConfig.getIsEnabled());
                    }
                    if (keepMcp) {
                        copyToolMcpOverride(existingConfig, config);
                    }
                    if (keepSkill) {
                        copySkillOverride(existingConfig, config);
                    }
                    if (keepModel) {
                        copyModelOverride(existingConfig, config);
                    }
                    if (keepWorkflow && existingConfig != null && existingConfig.getModule() != null
                            && config.getModule() != null) {
                        AiAgentConfigTableVO.Module existingModule = existingConfig.getModule();
                        config.getModule().setAgents(existingModule.getAgents());
                        config.getModule().setAgentWorkflows(existingModule.getAgentWorkflows());
                        config.getModule().setRunner(existingModule.getRunner());
                    }
                    if (Objects.equals(existingConfig, config)) {
                        continue;
                    }
                    int nextRevision = (existing.getRevision() == null ? 1 : existing.getRevision()) + 1;
                    configRepository.upsert(AiAgentConfigRecord.builder()
                            .config(config)
                            .revision(nextRevision)
                            .nameOverridden(keepName)
                            .enabledOverridden(keepEnabled)
                            .mcpOverridden(keepMcp)
                            .skillOverridden(keepSkill)
                            .modelOverridden(keepModel)
                            .workflowOverridden(keepWorkflow)
                            .build());
                    log.info("YAML 智能体配置已同步更新：agentId={}, revision={}", agentId, nextRevision);
                    changed++;
                } finally {
                    lock.unlock();
                }
            } catch (Exception e) {
                log.warn("同步 YAML 智能体配置 {} 失败：{}", entry.getKey(), describeError(e));
            }
        }
        return changed;
    }

    private void validateAgentId(String agentId) {
        if (StringUtils.isBlank(agentId) || !AGENT_ID_PATTERN.matcher(agentId).matches()) {
            throw new IllegalArgumentException("agentId 只能包含字母、数字、下划线或短横线，长度 1~64");
        }
    }

    /**
     * 回填被隐藏的真实提示词：只处理提交配置中仍为脱敏占位的子智能体，用户新填或新增子智能体的提示词保持不变。
     * 先按名称匹配；名称被改过时按同一位置回退（仅当该来源项未被其他子智能体按名称占用，避免新插入节点误拿提示词）。
     */
    private void inheritMaskedInstructions(AiAgentConfigTableVO sourceConfig, AiAgentConfigTableVO targetConfig,
                                           String actionName) {
        if (targetConfig == null || targetConfig.getModule() == null
                || targetConfig.getModule().getAgents() == null) {
            return;
        }
        List<AiAgentConfigTableVO.Module.Agent> targetAgents = targetConfig.getModule().getAgents();
        List<AiAgentConfigTableVO.Module.Agent> sourceAgents = sourceConfig == null || sourceConfig.getModule() == null
                ? null : sourceConfig.getModule().getAgents();
        if (sourceAgents == null) {
            sourceAgents = List.of();
        }
        Map<String, Integer> sourceIndexByName = new HashMap<>();
        for (int i = 0; i < sourceAgents.size(); i++) {
            AiAgentConfigTableVO.Module.Agent item = sourceAgents.get(i);
            if (item != null) {
                String name = StringUtils.trimToEmpty(item.getName());
                if (StringUtils.isNotBlank(name)) {
                    sourceIndexByName.putIfAbsent(name, i);
                }
            }
        }
        boolean[] sourceUsed = new boolean[sourceAgents.size()];
        List<Integer> pending = new ArrayList<>();
        for (int i = 0; i < targetAgents.size(); i++) {
            AiAgentConfigTableVO.Module.Agent item = targetAgents.get(i);
            if (item == null) {
                continue;
            }
            if (!isMaskedInstruction(item.getInstruction())) {
                // 用户新填/新增子智能体的提示词：保持明文并标记为可见
                item.setPromptHidden(false);
                continue;
            }
            Integer sourceIndex = sourceIndexByName.get(StringUtils.trimToEmpty(item.getName()));
            if (sourceIndex != null && isUsableInstruction(sourceAgents.get(sourceIndex))) {
                item.setInstruction(sourceAgents.get(sourceIndex).getInstruction());
                item.setPromptHidden(true);
                sourceUsed[sourceIndex] = true;
            } else {
                pending.add(i);
            }
        }
        for (Integer index : pending) {
            if (index < sourceAgents.size() && !sourceUsed[index] && isUsableInstruction(sourceAgents.get(index))) {
                targetAgents.get(index).setInstruction(sourceAgents.get(index).getInstruction());
                targetAgents.get(index).setPromptHidden(true);
                sourceUsed[index] = true;
            }
        }
        for (AiAgentConfigTableVO.Module.Agent item : targetAgents) {
            if (item != null && isMaskedInstruction(item.getInstruction())) {
                throw new IllegalArgumentException("提示词" + actionName + "失败：找不到来源子智能体「"
                        + StringUtils.trimToEmpty(item.getName()) + "」对应的提示词");
            }
        }
    }

    private boolean isMaskedInstruction(String instruction) {
        return instruction != null && MASKED_INSTRUCTION.equals(instruction.trim());
    }

    private boolean isUsableInstruction(AiAgentConfigTableVO.Module.Agent sourceAgent) {
        return sourceAgent != null && StringUtils.isNotBlank(sourceAgent.getInstruction())
                && !isMaskedInstruction(sourceAgent.getInstruction());
    }

    /** 自定义技能只允许 directory（本机目录）类型：空类型归一为 directory，其余类型（resource 等）直接拒绝 */
    private void normalizeAndValidateCustomSkills(List<AiAgentConfigTableVO.Module.ChatModel.Skill> skillList) {
        if (skillList == null) {
            return;
        }
        for (int i = 0; i < skillList.size(); i++) {
            AiAgentConfigTableVO.Module.ChatModel.Skill skill = skillList.get(i);
            if (skill == null) {
                continue;
            }
            String type = skill.getType();
            if (StringUtils.isBlank(type)) {
                skill.setType("directory");
                continue;
            }
            if (!"directory".equalsIgnoreCase(type.trim())) {
                throw new IllegalArgumentException("自定义技能仅支持 directory（本机目录）类型，第 "
                        + (i + 1) + " 个技能为 " + type);
            }
            skill.setType("directory");
        }
    }

    /** null 与空列表视为同一“未配置”状态，避免前端传 [] 被误判为修改并错误标记 override */
    private boolean sameListIgnoringEmpty(List<?> left, List<?> right) {
        boolean leftEmpty = left == null || left.isEmpty();
        boolean rightEmpty = right == null || right.isEmpty();
        if (leftEmpty && rightEmpty) {
            return true;
        }
        return Objects.equals(left, right);
    }

    /** 把用户自定义的 MCP 列表覆盖到最新 YAML 配置上（没有则回退到 YAML 原值） */
    private void copyToolMcpOverride(AiAgentConfigTableVO source, AiAgentConfigTableVO target) {
        AiAgentConfigTableVO.Module.ChatModel sourceChat = chatModelOf(source);
        if (sourceChat == null || target == null) {
            return;
        }
        if (target.getModule() == null) {
            target.setModule(new AiAgentConfigTableVO.Module());
        }
        AiAgentConfigTableVO.Module.ChatModel targetChat = target.getModule().getChatModel();
        if (targetChat == null) {
            targetChat = new AiAgentConfigTableVO.Module.ChatModel();
            target.getModule().setChatModel(targetChat);
        }
        targetChat.setToolMcpList(sourceChat.getToolMcpList() == null
                ? null : new ArrayList<>(sourceChat.getToolMcpList()));
    }

    /** 把用户自定义的技能列表覆盖到最新 YAML 配置上（没有则回退到 YAML 原值） */
    private void copySkillOverride(AiAgentConfigTableVO source, AiAgentConfigTableVO target) {
        AiAgentConfigTableVO.Module.ChatModel sourceChat = chatModelOf(source);
        if (sourceChat == null || target == null) {
            return;
        }
        if (target.getModule() == null) {
            target.setModule(new AiAgentConfigTableVO.Module());
        }
        AiAgentConfigTableVO.Module.ChatModel targetChat = target.getModule().getChatModel();
        if (targetChat == null) {
            targetChat = new AiAgentConfigTableVO.Module.ChatModel();
            target.getModule().setChatModel(targetChat);
        }
        targetChat.setSkillList(sourceChat.getSkillList() == null
                ? null : new ArrayList<>(sourceChat.getSkillList()));
    }

    /** 把用户自定义的模型接入（Base URL / API Key / 路径 / 模型名称）整体覆盖到最新 YAML 配置上 */
    private void copyModelOverride(AiAgentConfigTableVO source, AiAgentConfigTableVO target) {
        if (source == null || source.getModule() == null || target == null) {
            return;
        }
        if (target.getModule() == null) {
            target.setModule(new AiAgentConfigTableVO.Module());
        }
        AiAgentConfigTableVO.Module.AiApi sourceAiApi = source.getModule().getAiApi();
        if (sourceAiApi != null) {
            AiAgentConfigTableVO.Module.AiApi targetAiApi = target.getModule().getAiApi();
            if (targetAiApi == null) {
                targetAiApi = new AiAgentConfigTableVO.Module.AiApi();
                target.getModule().setAiApi(targetAiApi);
            }
            targetAiApi.setModelProviderId(sourceAiApi.getModelProviderId());
            targetAiApi.setBaseUrl(sourceAiApi.getBaseUrl());
            targetAiApi.setApiKey(sourceAiApi.getApiKey());
            targetAiApi.setCompletionsPath(sourceAiApi.getCompletionsPath());
            targetAiApi.setEmbeddingsPath(sourceAiApi.getEmbeddingsPath());
        }
        AiAgentConfigTableVO.Module.ChatModel sourceChat = source.getModule().getChatModel();
        if (sourceChat != null) {
            AiAgentConfigTableVO.Module.ChatModel targetChat = target.getModule().getChatModel();
            if (targetChat == null) {
                targetChat = new AiAgentConfigTableVO.Module.ChatModel();
                target.getModule().setChatModel(targetChat);
            }
            targetChat.setModel(sourceChat.getModel());
        }
    }

    private AiAgentConfigTableVO.Module.ChatModel chatModelOf(AiAgentConfigTableVO config) {
        if (config == null || config.getModule() == null) {
            return null;
        }
        return config.getModule().getChatModel();
    }

    private ReentrantLock lockFor(String agentId) {
        return locks.computeIfAbsent(agentId, key -> new ReentrantLock());
    }

    private String extractApiKey(AiAgentConfigTableVO config) {
        if (config == null || config.getModule() == null || config.getModule().getAiApi() == null) {
            return null;
        }
        return config.getModule().getAiApi().getApiKey();
    }

    /** 提取根因消息用于展示；不记录配置内容，避免泄漏密钥 */
    private String describeError(Throwable e) {
        if (e == null) {
            return "未知错误";
        }
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = StringUtils.defaultIfBlank(root.getMessage(), e.getMessage());
        message = StringUtils.defaultIfBlank(message, e.getClass().getSimpleName());
        message = message.replaceAll("(?i)(api[-_]?key\\s*[=:]\\s*)\\S+", "$1***");
        return message.length() > MAX_ERROR_LENGTH ? message.substring(0, MAX_ERROR_LENGTH) + "…" : message;
    }
}