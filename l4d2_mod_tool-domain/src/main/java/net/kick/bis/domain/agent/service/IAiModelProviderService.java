package net.kick.bis.domain.agent.service;

/*
 * 文件职责：模型配置库管理服务端口——主表与子表模型的增删改查、引用检查与变更后重新应用。
 * 所属领域：agent。
 */

import net.kick.bis.domain.agent.model.valobj.AiModelProvider;
import net.kick.bis.domain.agent.model.valobj.AiModelProviderMutationResult;

import java.util.List;

/**
 * 模型配置库管理接口。
 */
public interface IAiModelProviderService {

    /**
     * 查询全部模型配置主表（含模型列表）。
     */
    List<AiModelProvider> listProviders();

    /**
     * 查询单个模型配置主表（含模型列表）。
     *
     * @throws IllegalArgumentException 主表不存在
     */
    AiModelProvider getProvider(Long id);

    /**
     * 新建主表配置；apiKey 可为空。
     */
    AiModelProviderMutationResult createProvider(AiModelProvider provider);

    /**
     * 修改主表配置；apiKey 为空白且未 clearApiKey 时沿用旧密钥。
     * 连接信息（URL / 密钥 / 路径）变化后自动尝试重新应用引用它的已启用智能体。
     */
    AiModelProviderMutationResult updateProvider(Long id, String name, String baseUrl, String apiKey,
                                                 Boolean clearApiKey, String completionsPath, String embeddingsPath);

    /**
     * 向主表添加模型 ID；同一主表内重复会被拒绝。
     */
    AiModelProviderMutationResult addModel(Long providerId, String modelName);

    /**
     * 删除主表下的模型 ID；被智能体引用时拒绝并列出智能体名称。
     */
    AiModelProviderMutationResult deleteModel(Long providerId, String modelName);

    /**
     * 删除主表及其全部子表模型；被任何智能体引用时拒绝并列出智能体名称。
     */
    boolean deleteProvider(Long providerId);
}