package net.kick.bis.domain.agent.adapter.repository;

/*
 * 文件职责：智能体配置仓储端口——读写 ai_agent_config 表。
 * 所属领域：agent。
 * 关键依赖：AiAgentConfigRecord。
 * 被谁调用：AiAgentConfigService / 启动引导。
 * 数据来源/去向：SQLite ai_agent_config 表 ↔ AiAgentConfigRecord；由 infrastructure 层实现。
 */

import net.kick.bis.domain.agent.model.valobj.AiAgentConfigRecord;

import java.util.List;

/**
 * 智能体配置仓储端口。
 */
public interface IAiAgentConfigRepository {

    /**
     * 查询全部未删除的智能体配置。
     *
     * @return 按 agent_id 升序排列的记录；没有数据时返回空列表
     * 副作用：只读 ai_agent_config 表
     */
    List<AiAgentConfigRecord> findAll();

    /**
     * 按智能体 ID 查询配置。
     *
     * @param agentId 智能体 ID
     * @return 配置记录；不存在或已逻辑删除时返回 null
     * 副作用：只读 ai_agent_config 表
     */
    AiAgentConfigRecord findByAgentId(String agentId);

    /**
     * 查询引用了指定模型配置主表的所有智能体配置（含禁用配置，供引用检查与批量重新应用）。
     *
     * @param modelProviderId 模型配置主表 ID
     * @return 按 agent_id 升序排列的原始配置记录（未解析模型库快照）
     */
    List<AiAgentConfigRecord> findByModelProviderId(Long modelProviderId);

    /**
     * 判断配置表是否没有有效记录（用于 YAML 种子首次导入）。
     *
     * @return true 表示没有可读取的配置
     * 副作用：只读 ai_agent_config 表
     */
    boolean isEmpty();

    /**
     * 新增或覆盖一条配置（按 agent_id UPSERT，已逻辑删除的行会被恢复）。
     *
     * @param record 配置记录，revision 由调用方计算并传入
     * 副作用：写入或更新 ai_agent_config 表一行
     */
    void upsert(AiAgentConfigRecord record);

    /**
     * 按智能体 ID 逻辑删除配置（deleted=1，保留原始记录用于排查与版本恢复）。
     *
     * @param agentId 智能体 ID
     * @return true 表示确实删除了一条未删除的配置；不存在或已删除返回 false
     * 副作用：更新 ai_agent_config 表一行的 deleted / update_time
     */
    boolean deleteByAgentId(String agentId);
}