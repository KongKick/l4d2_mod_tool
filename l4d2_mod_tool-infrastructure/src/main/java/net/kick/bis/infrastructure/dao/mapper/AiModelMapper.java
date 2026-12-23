package net.kick.bis.infrastructure.dao.mapper;

/*
 * 文件职责：ai_model（模型配置子表）的 MyBatis Mapper。
 * 所属层：infrastructure / dao.mapper。
 * 数据流：AiModelProviderRepositoryImpl → 本接口 → ai_model 表。
 */

import net.kick.bis.infrastructure.dao.po.AiModelPO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 模型配置子表 Mapper（联合主键，使用显式 SQL 避免 MyBatis-Plus 单主键映射限制）。
 */
@Mapper
public interface AiModelMapper {

    @Select("""
            SELECT provider_id, model_name, create_time, update_time
              FROM ai_model
             ORDER BY provider_id ASC, create_time ASC, model_name ASC
            """)
    List<AiModelPO> findAll();

    @Select("""
            SELECT provider_id, model_name, create_time, update_time
              FROM ai_model
             WHERE provider_id = #{providerId}
             ORDER BY create_time ASC, model_name ASC
            """)
    List<AiModelPO> findByProviderId(@Param("providerId") Long providerId);

    @Insert("""
            INSERT INTO ai_model (provider_id, model_name, create_time, update_time)
            VALUES (#{providerId}, #{modelName}, #{createTime}, #{updateTime})
            """)
    int insert(AiModelPO po);

    @Delete("""
            DELETE FROM ai_model
             WHERE provider_id = #{providerId} AND model_name = #{modelName}
            """)
    int deleteModel(@Param("providerId") Long providerId, @Param("modelName") String modelName);

    @Delete("DELETE FROM ai_model WHERE provider_id = #{providerId}")
    int deleteByProviderId(@Param("providerId") Long providerId);
}