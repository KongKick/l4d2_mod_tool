package net.kick.bis.infrastructure.dao.mapper;

/*
 * 文件职责：ai_chat_tool_backup 表的 MyBatis-Plus Mapper。
 * 所属层：infrastructure / dao.mapper。
 * 关键依赖：AiChatToolBackupPO、BaseMapper。
 * 数据流：AiChatToolBackupRepositoryImpl → 本接口 → ai_chat_tool_backup 表。
 * 结构说明：新增用 BaseMapper.insert；回填结果与恢复状态用显式 SQL，避免 MyBatis-Plus 默认 updateById 在 native image 下的解析问题。
 */

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import net.kick.bis.infrastructure.dao.po.AiChatToolBackupPO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

/**
 * 智能体工具文件备份表 Mapper。
 */
@Mapper
public interface AiChatToolBackupMapper extends BaseMapper<AiChatToolBackupPO> {

    /**
     * 查询某轮次内某个目标路径已有的备份记录。
     */
    @Select("""
            SELECT * FROM ai_chat_tool_backup
             WHERE turn_id = #{turnId} AND target_path = #{targetPath} AND deleted = 0
             LIMIT 1
            """)
    AiChatToolBackupPO selectByTurnAndPath(@Param("turnId") String turnId,
                                           @Param("targetPath") String targetPath);

    /**
     * 取某轮次下一个工具调用顺序号（当前最大值 + 1）。
     */
    @Select("""
            SELECT COALESCE(MAX(tool_call_order), 0) + 1
              FROM ai_chat_tool_backup
             WHERE turn_id = #{turnId}
            """)
    int nextToolCallOrder(@Param("turnId") String turnId);

    /**
     * 工具返回后回填修改后的文件状态。
     */
    @Update("""
            UPDATE ai_chat_tool_backup
               SET after_sha256 = #{afterSha256},
                   after_size = #{afterSize},
                   after_existed = #{afterExisted},
                   status = #{status},
                   error_message = #{errorMessage},
                   update_time = #{now}
             WHERE id = #{id} AND deleted = 0
            """)
    int updateAfter(@Param("id") String id,
                    @Param("afterSha256") String afterSha256,
                    @Param("afterSize") Long afterSize,
                    @Param("afterExisted") Boolean afterExisted,
                    @Param("status") String status,
                    @Param("errorMessage") String errorMessage,
                    @Param("now") LocalDateTime now);

    /**
     * 回填元数据类记录的工具执行后补充信息。
     */
    @Update("""
            UPDATE ai_chat_tool_backup
               SET metadata_after_json = #{metadataAfterJson},
                   status = #{status},
                   error_message = #{errorMessage},
                   update_time = #{now}
             WHERE id = #{id} AND deleted = 0
            """)
    int updateMetadataAfter(@Param("id") String id,
                            @Param("metadataAfterJson") String metadataAfterJson,
                            @Param("status") String status,
                            @Param("errorMessage") String errorMessage,
                            @Param("now") LocalDateTime now);

    /**
     * 回填文件恢复状态。
     */
    @Update("""
            UPDATE ai_chat_tool_backup
               SET status = #{status},
                   error_message = #{errorMessage},
                   restore_time = #{restoreTime},
                   update_time = #{now}
             WHERE id = #{id} AND deleted = 0
            """)
    int updateRestore(@Param("id") String id,
                      @Param("status") String status,
                      @Param("errorMessage") String errorMessage,
                      @Param("restoreTime") LocalDateTime restoreTime,
                      @Param("now") LocalDateTime now);
}