package net.kick.bis.infrastructure.dao.mapper;

/*
 * 文件职责：ai_model_provider（模型配置主表）的 MyBatis Mapper。
 * 所属层：infrastructure / dao.mapper。
 * 数据流：AiModelProviderRepositoryImpl → 本接口 → ai_model_provider 表。
 */

import net.kick.bis.infrastructure.dao.po.AiModelProviderPO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 模型配置主表 Mapper（显式 SQL，便于原生镜像与 SQLite 自增主键兼容）。
 */
@Mapper
public interface AiModelProviderMapper {

    @Select("""
            SELECT id, name, base_url, api_key, completions_path, embeddings_path, create_time, update_time
              FROM ai_model_provider
             ORDER BY id ASC
            """)
    List<AiModelProviderPO> findAll();

    @Select("""
            SELECT id, name, base_url, api_key, completions_path, embeddings_path, create_time, update_time
              FROM ai_model_provider
             WHERE id = #{id}
            """)
    AiModelProviderPO findById(@Param("id") Long id);

    @Insert("""
            INSERT INTO ai_model_provider (name, base_url, api_key, completions_path, embeddings_path,
                                           create_time, update_time)
            VALUES (#{name}, #{baseUrl}, #{apiKey}, #{completionsPath}, #{embeddingsPath},
                    #{createTime}, #{updateTime})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(AiModelProviderPO po);

    @Update("""
            UPDATE ai_model_provider
               SET name = #{name},
                   base_url = #{baseUrl},
                   api_key = #{apiKey},
                   completions_path = #{completionsPath},
                   embeddings_path = #{embeddingsPath},
                   update_time = #{updateTime}
             WHERE id = #{id}
            """)
    int update(AiModelProviderPO po);

    @Delete("DELETE FROM ai_model_provider WHERE id = #{id}")
    int deleteById(@Param("id") Long id);
}