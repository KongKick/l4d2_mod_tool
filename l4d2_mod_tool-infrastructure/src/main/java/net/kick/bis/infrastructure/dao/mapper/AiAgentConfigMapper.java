package net.kick.bis.infrastructure.dao.mapper;

/*
 * 文件职责：ai_agent_config 表的 MyBatis-Plus Mapper。
 * 所属层：infrastructure / dao.mapper。
 * 关键依赖：AiAgentConfigPO、BaseMapper。
 * 数据流：AiAgentConfigRepositoryImpl → 本接口 → ai_agent_config 表。
 */

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import net.kick.bis.infrastructure.dao.po.AiAgentConfigPO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

/**
 * 智能体配置表 Mapper。
 *
 * <p>写入使用 SQLite ON CONFLICT UPSERT：需要支持把 api_key 等字段清空为 NULL，
 * 避免 MyBatis-Plus 默认更新策略忽略 null 字段；逻辑删除过的同一 agentId 再次保存会恢复原行。
 */
@Mapper
public interface AiAgentConfigMapper extends BaseMapper<AiAgentConfigPO> {

    /**
     * 新增或覆盖一条智能体配置。
     *
     * <p>create_time 首次插入后保持不变；逻辑删除行重新保存时恢复为未删除。
     *
     * @param po 配置行（字段可为 null，表示清空该列）
     * @return 受影响行数
     */
    @Insert("""
            INSERT INTO ai_agent_config (agent_id, agent_name, agent_desc, enabled, base_url, api_key,
                                         completions_path, embeddings_path, model, model_provider_id, config_json, revision,
                                         name_overridden, enabled_overridden, mcp_overridden, skill_overridden, model_overridden,
                                         workflow_overridden, prompt_hidden, create_time, update_time, deleted)
            VALUES (#{agentId}, #{agentName}, #{agentDesc}, #{enabled}, #{baseUrl}, #{apiKey},
                    #{completionsPath}, #{embeddingsPath}, #{model}, #{modelProviderId}, #{configJson}, #{revision},
                    #{nameOverridden}, #{enabledOverridden}, #{mcpOverridden}, #{skillOverridden}, #{modelOverridden},
                    #{workflowOverridden}, #{promptHidden}, #{createTime}, #{updateTime}, 0)
            ON CONFLICT(agent_id) DO UPDATE SET
                agent_name = excluded.agent_name,
                agent_desc = excluded.agent_desc,
                enabled = excluded.enabled,
                base_url = excluded.base_url,
                api_key = excluded.api_key,
                completions_path = excluded.completions_path,
                embeddings_path = excluded.embeddings_path,
                model = excluded.model,
                model_provider_id = excluded.model_provider_id,
                config_json = excluded.config_json,
                revision = excluded.revision,
                name_overridden = excluded.name_overridden,
                enabled_overridden = excluded.enabled_overridden,
                mcp_overridden = excluded.mcp_overridden,
                skill_overridden = excluded.skill_overridden,
                model_overridden = excluded.model_overridden,
                workflow_overridden = excluded.workflow_overridden,
                prompt_hidden = excluded.prompt_hidden,
                update_time = excluded.update_time,
                deleted = 0
            """)
    int upsert(AiAgentConfigPO po);

    /**
     * 逻辑删除一条未删除的智能体配置。
     *
     * <p>显式 UPDATE 而不走 BaseMapper#deleteById：MyBatis-Plus 3.5.18 的 deleteById 默认方法在 native image 下
     * 无法正常解析 mapper，这里与项目其它仓储保持一致，直接更新 deleted 与 update_time。
     *
     * @param agentId 智能体 ID
     * @param now     更新时间
     * @return 受影响行数
     */
    @Update("""
            UPDATE ai_agent_config
               SET deleted = 1, update_time = #{now}
             WHERE agent_id = #{agentId} AND deleted = 0
            """)
    int logicalDelete(@Param("agentId") String agentId, @Param("now") LocalDateTime now);
}