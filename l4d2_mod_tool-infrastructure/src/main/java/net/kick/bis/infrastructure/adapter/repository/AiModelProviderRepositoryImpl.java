package net.kick.bis.infrastructure.adapter.repository;

/*
 * 文件职责：模型配置库仓储的 SQLite 实现，负责主表/子表 PO ↔ 领域对象转换。
 * 所属层：infrastructure / adapter.repository。
 * 关键依赖：AiModelProviderMapper、AiModelMapper、AiModelProviderPO、AiModelPO。
 * 数据流：AiModelProviderService → IAiModelProviderRepository → 本类 → ai_model_provider / ai_model 表。
 */

import net.kick.bis.domain.agent.adapter.repository.IAiModelProviderRepository;
import net.kick.bis.domain.agent.model.valobj.AiModelProvider;
import net.kick.bis.infrastructure.dao.mapper.AiModelMapper;
import net.kick.bis.infrastructure.dao.mapper.AiModelProviderMapper;
import net.kick.bis.infrastructure.dao.po.AiModelPO;
import net.kick.bis.infrastructure.dao.po.AiModelProviderPO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 模型配置库仓储实现。
 */
@Component
public class AiModelProviderRepositoryImpl implements IAiModelProviderRepository {

    @Autowired
    private AiModelProviderMapper providerMapper;

    @Autowired
    private AiModelMapper modelMapper;

    @Override
    public List<AiModelProvider> findAll() {
        List<AiModelProviderPO> rows = providerMapper.findAll();
        if (rows == null || rows.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, List<String>> modelsByProvider = new LinkedHashMap<>();
        List<AiModelPO> modelRows = modelMapper.findAll();
        if (modelRows != null) {
            for (AiModelPO model : modelRows) {
                if (model == null || model.getProviderId() == null || model.getModelName() == null) {
                    continue;
                }
                modelsByProvider.computeIfAbsent(model.getProviderId(), key -> new ArrayList<>())
                        .add(model.getModelName());
            }
        }
        List<AiModelProvider> result = new ArrayList<>(rows.size());
        for (AiModelProviderPO po : rows) {
            result.add(toProvider(po, modelsByProvider.getOrDefault(po.getId(), new ArrayList<>())));
        }
        return result;
    }

    @Override
    public AiModelProvider findById(Long id) {
        if (id == null) {
            return null;
        }
        AiModelProviderPO po = providerMapper.findById(id);
        if (po == null) {
            return null;
        }
        List<String> models = new ArrayList<>();
        List<AiModelPO> modelRows = modelMapper.findByProviderId(id);
        if (modelRows != null) {
            for (AiModelPO model : modelRows) {
                if (model != null && model.getModelName() != null) {
                    models.add(model.getModelName());
                }
            }
        }
        return toProvider(po, models);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public AiModelProvider insert(AiModelProvider provider) {
        LocalDateTime now = LocalDateTime.now();
        AiModelProviderPO po = AiModelProviderPO.builder()
                .name(provider.getName())
                .baseUrl(provider.getBaseUrl())
                .apiKey(provider.getApiKey())
                .completionsPath(provider.getCompletionsPath())
                .embeddingsPath(provider.getEmbeddingsPath())
                .createTime(now)
                .updateTime(now)
                .build();
        providerMapper.insert(po);
        // 初始模型与主表同事务入库：子表插入失败时主表一并回滚
        List<String> initialModels = provider.getModels();
        if (initialModels != null && !initialModels.isEmpty()) {
            for (String modelName : initialModels) {
                modelMapper.insert(AiModelPO.builder()
                        .providerId(po.getId())
                        .modelName(modelName)
                        .createTime(now)
                        .updateTime(now)
                        .build());
            }
        }
        return findById(po.getId());
    }

    @Override
    public void update(AiModelProvider provider) {
        AiModelProviderPO po = AiModelProviderPO.builder()
                .id(provider.getId())
                .name(provider.getName())
                .baseUrl(provider.getBaseUrl())
                .apiKey(provider.getApiKey())
                .completionsPath(provider.getCompletionsPath())
                .embeddingsPath(provider.getEmbeddingsPath())
                .updateTime(LocalDateTime.now())
                .build();
        providerMapper.update(po);
    }

    @Override
    public boolean deleteById(Long id) {
        if (id == null) {
            return false;
        }
        modelMapper.deleteByProviderId(id);
        return providerMapper.deleteById(id) > 0;
    }

    @Override
    public void addModel(Long providerId, String modelName) {
        LocalDateTime now = LocalDateTime.now();
        modelMapper.insert(AiModelPO.builder()
                .providerId(providerId)
                .modelName(modelName)
                .createTime(now)
                .updateTime(now)
                .build());
    }

    @Override
    public boolean deleteModel(Long providerId, String modelName) {
        if (providerId == null || modelName == null) {
            return false;
        }
        return modelMapper.deleteModel(providerId, modelName) > 0;
    }

    private AiModelProvider toProvider(AiModelProviderPO po, List<String> models) {
        return AiModelProvider.builder()
                .id(po.getId())
                .name(po.getName() == null ? "" : po.getName())
                .baseUrl(po.getBaseUrl() == null ? "" : po.getBaseUrl())
                .apiKey(po.getApiKey())
                .completionsPath(po.getCompletionsPath() == null ? "" : po.getCompletionsPath())
                .embeddingsPath(po.getEmbeddingsPath() == null ? "" : po.getEmbeddingsPath())
                .models(models == null ? new ArrayList<>() : new ArrayList<>(models))
                .build();
    }
}