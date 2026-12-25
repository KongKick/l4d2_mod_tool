package net.kick.bis.domain.agent.adapter.repository;

/*
 * 文件职责：工具文件备份仓储端口——读写 ai_chat_tool_backup 表。
 * 所属领域：agent。
 * 关键依赖：AiChatToolBackupRecord。
 * 被谁调用：ToolFileBackupService（写前快照、工具返回回填、轮次回滚恢复）。
 * 数据来源/去向：SQLite ai_chat_tool_backup 表 ↔ AiChatToolBackupRecord；由 infrastructure 层实现。
 */

import net.kick.bis.domain.agent.model.valobj.AiChatToolBackupRecord;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 智能体工具文件备份仓储端口。
 */
public interface IAiChatToolBackupRepository {

    /**
     * 新增一条写前备份记录。
     *
     * @param record 备份记录
     */
    void create(AiChatToolBackupRecord record);

    /**
     * 查询某一轮次内某个目标路径已有的备份记录（同轮重复触碰同一文件时复用写前快照）。
     *
     * @param turnId     轮次 ID
     * @param targetPath 规范化目标路径
     * @return 已存在的记录；不存在返回 null
     */
    AiChatToolBackupRecord findByTurnIdAndTargetPath(String turnId, String targetPath);

    /**
     * 获取某轮次下一个工具调用顺序号（当前最大值 + 1）。
     *
     * @param turnId 轮次 ID
     * @return 顺序号，从 1 开始
     */
    int nextToolCallOrder(String turnId);

    /**
     * 工具返回后回填修改后的文件状态。
     *
     * @param id          备份记录 ID
     * @param afterSha256 修改后 SHA-256（文件不存在时为 null）
     * @param afterSize   修改后文件大小（文件不存在时为 null）
     * @param afterExisted 工具执行后目标是否存在
     * @param status      状态：applied / partial / failed
     * @param errorMessage 错误信息（可为 null）
     */
    void updateAfter(String id, String afterSha256, Long afterSize, Boolean afterExisted,
                     String status, String errorMessage);

    /**
     * 回填元数据类记录（effect_kind=metadata）工具执行后的补充信息。
     *
     * @param id                 记录 ID
     * @param metadataAfterJson  执行后补充信息 JSON（例如新增回收站条目 ID）
     * @param status             状态：applied / partial / failed
     * @param errorMessage       错误信息
     */
    void updateMetadataAfter(String id, String metadataAfterJson, String status, String errorMessage);

    /**
     * 查询若干轮次关联的全部备份记录，按创建时间升序。
     *
     * @param turnIds 轮次 ID 列表
     * @return 备份记录列表；turnIds 为空返回空列表
     */
    List<AiChatToolBackupRecord> listByTurnIds(List<String> turnIds);

    /**
     * 回填文件恢复状态。
     *
     * @param id          备份记录 ID
     * @param status      状态：restored / skipped_conflict / failed
     * @param errorMessage 错误信息（可为 null）
     * @param restoreTime 恢复时间
     */
    void updateRestore(String id, String status, String errorMessage, LocalDateTime restoreTime);
}