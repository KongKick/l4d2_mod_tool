package net.kick.bis.domain.agent.service.config;

/*
 * 文件职责：模型供应商库管理实现——主表/子表校验、密钥沿用语义、引用删除保护与变更后重新应用。
 * 所属领域：agent。
 * 关键依赖：IAiModelProviderRepository、IAiAgentConfigRepository、IAiAgentConfigService。
 * 数据来源/去向：ai_model_provider / ai_model 表 ↔ 本服务；变更连接信息后调用智能体配置服务重新装配。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.adapter.repository.IAiAgentConfigRepository;
import net.kick.bis.domain.agent.adapter.repository.IAiModelProviderRepository;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigRecord;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiModelProvider;
import net.kick.bis.domain.agent.model.valobj.AiModelProviderMutationResult;
import net.kick.bis.domain.agent.service.IAiAgentConfigService;
import net.kick.bis.domain.agent.service.IAiModelProviderService;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 模型供应商库管理实现。
 */
@Slf4j
@Service
public class AiModelProviderServiceImpl implements IAiModelProviderService {

    private static final String DEFAULT_COMPLETIONS_PATH = "v1/chat/completions";
    private static final String DEFAULT_EMBEDDINGS_PATH = "v1/embeddings";
    private static final int MAX_NAME_LENGTH = 128;
    private static final int MAX_URL_LENGTH = 1000;
    private static final int MAX_PATH_LENGTH = 300;
    private static final int MAX_MODEL_NAME_LENGTH = 200;

    @Autowired
    private IAiModelProviderRepository providerRepository;

    @Autowired
    private IAiAgentConfigRepository configRepository;

    @Autowired
    private IAiAgentConfigService aiAgentConfigService;

    @Override
    public List<AiModelProvider> listProviders() {
        List<AiModelProvider> providers = providerRepository.findAll();
        return providers == null ? new ArrayList<>() : providers;
    }

    @Override
    public AiModelProvider getProvider(Long id) {
        return requireProvider(id);
    }

    @Override
    public AiModelProviderMutationResult createProvider(AiModelProvider provider) {
        if (provider == null) {
            throw new IllegalArgumentException("模型供应商不能为空");
        }
        String name = validateName(provider.getName(), null);
        String baseUrl = validateBaseUrl(provider.getBaseUrl());
        String completionsPath = normalizePath(provider.getCompletionsPath(), DEFAULT_COMPLETIONS_PATH, "Completions 路径");
        String embeddingsPath = normalizePath(provider.getEmbeddingsPath(), DEFAULT_EMBEDDINGS_PATH, "Embeddings 路径");
        String apiKey = StringUtils.trimToNull(provider.getApiKey());
        // 先完整校验初始模型列表，再在同一事务中写入主表与子表，避免只入库一半
        List<String> initialModels = validateInitialModels(provider.getModels());

        AiModelProvider toInsert = AiModelProvider.builder()
                .name(name)
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .completionsPath(completionsPath)
                .embeddingsPath(embeddingsPath)
                .models(initialModels)
                .build();
        AiModelProvider saved = providerRepository.insert(toInsert);
        log.info("模型供应商已创建：id={}, name={}, apiKeySet={}, modelCount={}", saved.getId(), saved.getName(),
                StringUtils.isNotBlank(saved.getApiKey()), initialModels.size());
        return result(saved, List.of());
    }

    @Override
    public AiModelProviderMutationResult updateProvider(Long id, String name, String baseUrl, String apiKey,
                                                       Boolean clearApiKey, String completionsPath,
                                                       String embeddingsPath) {
        AiModelProvider existing = requireProvider(id);
        String nextName = validateName(name, id);
        String nextBaseUrl = validateBaseUrl(baseUrl);
        String nextCompletionsPath = normalizePath(completionsPath, DEFAULT_COMPLETIONS_PATH, "Completions 路径");
        String nextEmbeddingsPath = normalizePath(embeddingsPath, DEFAULT_EMBEDDINGS_PATH, "Embeddings 路径");
        String nextKey;
        if (Boolean.TRUE.equals(clearApiKey)) {
            nextKey = null;
        } else if (StringUtils.isNotBlank(apiKey)) {
            nextKey = apiKey.trim();
        } else {
            nextKey = existing.getApiKey();
        }

        boolean connectionChanged = !Objects.equals(existing.getBaseUrl(), nextBaseUrl)
                || !Objects.equals(existing.getApiKey(), nextKey)
                || !Objects.equals(existing.getCompletionsPath(), nextCompletionsPath)
                || !Objects.equals(existing.getEmbeddingsPath(), nextEmbeddingsPath);
        boolean changed = connectionChanged || !Objects.equals(existing.getName(), nextName);

        AiModelProvider updated = AiModelProvider.builder()
                .id(existing.getId())
                .name(nextName)
                .baseUrl(nextBaseUrl)
                .apiKey(nextKey)
                .completionsPath(nextCompletionsPath)
                .embeddingsPath(nextEmbeddingsPath)
                .models(existing.getModels())
                .build();
        if (changed) {
            providerRepository.update(updated);
            existing = requireProvider(id);
        }

        List<String> warnings = new ArrayList<>();
        if (connectionChanged) {
            warnings.addAll(safeReapplyReferences(id));
        }
        log.info("模型供应商已更新：id={}, name={}, connectionChanged={}, warningCount={}",
                id, existing.getName(), connectionChanged, warnings.size());
        return result(existing, warnings);
    }

    @Override
    public AiModelProviderMutationResult addModel(Long providerId, String modelName) {
        AiModelProvider provider = requireProvider(providerId);
        String name = validateModelName(modelName);
        if (provider.getModels() != null && provider.getModels().contains(name)) {
            throw new IllegalArgumentException("模型 ID 已存在：" + name);
        }
        providerRepository.addModel(providerId, name);
        AiModelProvider updated = requireProvider(providerId);
        log.info("模型供应商已添加模型：providerId={}, model={}", providerId, name);
        return result(updated, List.of());
    }

    @Override
    public AiModelProviderMutationResult deleteModel(Long providerId, String modelName) {
        AiModelProvider provider = requireProvider(providerId);
        String name = validateModelName(modelName);
        if (provider.getModels() == null || !provider.getModels().contains(name)) {
            throw new IllegalArgumentException("模型不存在：" + name);
        }
        List<AiAgentConfigRecord> refs = referencingRecords(providerId, name);
        if (!refs.isEmpty()) {
            throw new IllegalArgumentException("该模型正在被以下智能体使用，无法删除：" + describeReferences(refs));
        }
        if (!providerRepository.deleteModel(providerId, name)) {
            throw new IllegalArgumentException("模型不存在：" + name);
        }
        AiModelProvider updated = requireProvider(providerId);
        log.info("模型供应商已删除模型：providerId={}, model={}", providerId, name);
        return result(updated, List.of());
    }

    @Override
    public boolean deleteProvider(Long providerId) {
        AiModelProvider provider = requireProvider(providerId);
        List<AiAgentConfigRecord> refs = referencingRecords(providerId, null);
        if (!refs.isEmpty()) {
            throw new IllegalArgumentException("该模型供应商正在被以下智能体使用，无法删除：" + describeReferences(refs));
        }
        boolean deleted = providerRepository.deleteById(provider.getId());
        if (deleted) {
            log.info("模型供应商已删除：id={}, name={}", providerId, provider.getName());
        }
        return deleted;
    }

    private AiModelProvider requireProvider(Long id) {
        if (id == null) {
            throw new IllegalArgumentException("模型供应商 ID 不能为空");
        }
        AiModelProvider provider = providerRepository.findById(id);
        if (provider == null) {
            throw new IllegalArgumentException("模型供应商不存在：" + id);
        }
        return provider;
    }

    private List<AiAgentConfigRecord> referencingRecords(Long providerId, String modelName) {
        List<AiAgentConfigRecord> records = configRepository.findByModelProviderId(providerId);
        if (records == null || records.isEmpty()) {
            return List.of();
        }
        if (modelName == null) {
            return records;
        }
        List<AiAgentConfigRecord> matched = new ArrayList<>();
        for (AiAgentConfigRecord record : records) {
            AiAgentConfigTableVO config = record == null ? null : record.getConfig();
            AiAgentConfigTableVO.Module module = config == null ? null : config.getModule();
            AiAgentConfigTableVO.Module.ChatModel chat = module == null ? null : module.getChatModel();
            String boundModel = chat == null ? null : StringUtils.trimToNull(chat.getModel());
            if (Objects.equals(boundModel, modelName)) {
                matched.add(record);
            }
        }
        return matched;
    }

    private String describeReferences(List<AiAgentConfigRecord> records) {
        List<String> labels = new ArrayList<>();
        for (AiAgentConfigRecord record : records) {
            AiAgentConfigTableVO config = record == null ? null : record.getConfig();
            AiAgentConfigTableVO.Agent agent = config == null ? null : config.getAgent();
            String agentId = agent == null ? null : StringUtils.trimToNull(agent.getAgentId());
            String agentName = agent == null ? null : StringUtils.trimToNull(agent.getAgentName());
            if (agentId == null && agentName == null) {
                continue;
            }
            String label = agentId == null ? agentName : (agentName == null ? agentId : agentId + " " + agentName);
            if (!labels.contains(label)) {
                labels.add(label);
            }
        }
        return labels.isEmpty() ? "未知智能体" : String.join("、", labels);
    }

    private List<String> safeReapplyReferences(Long providerId) {
        try {
            List<String> warnings = aiAgentConfigService.reapplyByModelProvider(providerId);
            return warnings == null ? new ArrayList<>() : new ArrayList<>(warnings);
        } catch (Exception e) {
            log.warn("模型供应商变更后重新应用引用智能体失败：providerId={}, error={}", providerId, describeError(e));
            List<String> warnings = new ArrayList<>();
            warnings.add("重新应用引用智能体失败：" + describeError(e));
            return warnings;
        }
    }

    private String validateName(String rawName, Long selfId) {
        String name = StringUtils.trimToNull(rawName);
        if (name == null) {
            throw new IllegalArgumentException("供应商名称不能为空");
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("供应商名称不能超过 " + MAX_NAME_LENGTH + " 个字符");
        }
        String duplicate = duplicateNameError(name, selfId);
        if (duplicate != null) {
            throw new IllegalArgumentException(duplicate);
        }
        return name;
    }

    private String duplicateNameError(String name, Long selfId) {
        List<AiModelProvider> all = providerRepository.findAll();
        if (all == null) {
            return null;
        }
        for (AiModelProvider item : all) {
            if (item == null || Objects.equals(item.getId(), selfId)) {
                continue;
            }
            if (name.equals(StringUtils.trimToNull(item.getName()))) {
                return "模型供应商名称已存在：" + name;
            }
        }
        return null;
    }

    private String validateBaseUrl(String rawBaseUrl) {
        String baseUrl = StringUtils.trimToNull(rawBaseUrl);
        if (baseUrl == null) {
            throw new IllegalArgumentException("Base URL 不能为空");
        }
        if (baseUrl.length() > MAX_URL_LENGTH) {
            throw new IllegalArgumentException("Base URL 不能超过 " + MAX_URL_LENGTH + " 个字符");
        }
        if (!baseUrl.startsWith("http://") && !baseUrl.startsWith("https://")) {
            throw new IllegalArgumentException("Base URL 必须以 http:// 或 https:// 开头");
        }
        if (baseUrl.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Base URL 不能包含控制字符");
        }
        return baseUrl;
    }

    private String normalizePath(String rawPath, String defaultPath, String label) {
        String path = StringUtils.trimToNull(rawPath);
        if (path == null) {
            return defaultPath;
        }
        if (path.length() > MAX_PATH_LENGTH) {
            throw new IllegalArgumentException(label + "不能超过 " + MAX_PATH_LENGTH + " 个字符");
        }
        if (path.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException(label + "不能包含控制字符");
        }
        return path;
    }

    /** 校验新建模型供应商时随主表提交的模型 ID 列表：去空白、校验格式并禁止重复 */
    private List<String> validateInitialModels(List<String> rawModels) {
        List<String> models = new ArrayList<>();
        if (rawModels == null || rawModels.isEmpty()) {
            return models;
        }
        for (String rawModel : rawModels) {
            String name = validateModelName(rawModel);
            if (models.contains(name)) {
                throw new IllegalArgumentException("模型 ID 重复：" + name);
            }
            models.add(name);
        }
        return models;
    }

    private String validateModelName(String rawModelName) {
        String name = StringUtils.trimToNull(rawModelName);
        if (name == null) {
            throw new IllegalArgumentException("模型 ID 不能为空");
        }
        if (name.length() > MAX_MODEL_NAME_LENGTH) {
            throw new IllegalArgumentException("模型 ID 不能超过 " + MAX_MODEL_NAME_LENGTH + " 个字符");
        }
        if (name.chars().anyMatch(Character::isISOControl) || name.contains("\n") || name.contains("\r")) {
            throw new IllegalArgumentException("模型 ID 不能包含换行或控制字符");
        }
        return name;
    }

    private AiModelProviderMutationResult result(AiModelProvider provider, List<String> warnings) {
        return AiModelProviderMutationResult.builder()
                .provider(provider)
                .warnings(warnings == null ? new ArrayList<>() : new ArrayList<>(warnings))
                .build();
    }

    private String describeError(Throwable e) {
        if (e == null) {
            return "未知错误";
        }
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = StringUtils.defaultIfBlank(root.getMessage(), e.getMessage());
        return StringUtils.defaultIfBlank(message, root.getClass().getSimpleName());
    }
}