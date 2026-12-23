package net.kick.bis.domain.agent.adapter.repository;

/*
 * 文件职责：模型配置库仓储端口——读写 ai_model_provider（主表）与 ai_model（子表）。
 * 所属领域：agent。
 * 关键依赖：AiModelProvider。
 * 数据来源/去向：SQLite ai_model_provider / ai_model 表 ↔ AiModelProvider；由 infrastructure 层实现。
 */

import net.kick.bis.domain.agent.model.valobj.AiModelProvider;

import java.util.List;

/**
 * 模型配置库仓储端口。
 */
public interface IAiModelProviderRepository {

    /**
     * 查询全部主表配置（含各自模型列表），按 id 升序。
     */
    List<AiModelProvider> findAll();

    /**
     * 按主表 ID 查询配置（含模型列表）。
     *
     * @return 不存在返回 null
     */
    AiModelProvider findById(Long id);

    /**
     * 新增主表配置及其初始模型列表并返回带自增 ID 的对象。
     * <p>主表与子表模型需在同一事务内写入，任一写入失败时整体回滚。
     */
    AiModelProvider insert(AiModelProvider provider);

    /**
     * 更新主表配置的名称、URL、密钥与路径（不修改子表模型列表）。
     */
    void update(AiModelProvider provider);

    /**
     * 删除主表及其全部子表模型。
     *
     * @return true 表示确实删除了一条主表记录
     */
    boolean deleteById(Long id);

    /**
     * 向主表添加一个模型 ID；调用方保证已检查主表存在且模型未重复。
     */
    void addModel(Long providerId, String modelName);

    /**
     * 删除主表下的指定模型 ID。
     *
     * @return true 表示确实删除了一条子表记录
     */
    boolean deleteModel(Long providerId, String modelName);
}