package net.kick.bis.domain.agent.model.valobj;

/*
 * 文件职责：写工具文件备份记录——一次写工具执行前保存的目标文件快照，供会话轮次回滚时恢复。
 * 所属领域：agent。
 * 数据来源/去向：ai_chat_tool_backup 表 ↔ 本记录；由 infrastructure 层 AiChatToolBackupRepositoryImpl 完成转换。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 智能体工具文件级备份记录。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiChatToolBackupRecord {

    /** 备份记录 ID（UUID） */
    private String id;

    /** 所属会话 ID */
    private String sessionId;

    /** 所属轮次 ID */
    private String turnId;

    /** 工具名 */
    private String toolName;

    /** 本轮内工具调用顺序 */
    private Integer toolCallOrder;

    /** 目标文件规范化绝对路径 */
    private String targetPath;

    /** 写前快照相对路径（相对 backups/agent 目录；原本不存在时为 null） */
    private String backupRelPath;

    /** 写前目标是否存在：true 存在，false 原本不存在 */
    private Boolean existedBefore;

    /** 写前文件大小（字节） */
    private Long fileSize;

    /** 写前内容 SHA-256 */
    private String beforeSha256;

    /** 工具执行后内容 SHA-256 */
    private String afterSha256;

    /** 工具执行后文件大小 */
    private Long afterSize;

    /** 工具执行后目标是否存在（false 表示工具把该路径移走/删除了） */
    private Boolean afterExisted;

    /** 记录类型：file 文件路径快照 / metadata 数据库元数据快照 / unsupported 不可逆操作标记 */
    private String effectKind;

    /** effect_kind=metadata：执行前元数据快照 JSON */
    private String metadataBeforeJson;

    /** effect_kind=metadata：执行后补充信息 JSON（例如新增回收站条目 ID） */
    private String metadataAfterJson;

    /** 状态：pending / applied / partial / failed / restored / skipped_conflict / unsupported */
    private String status;

    /** 错误信息 */
    private String errorMessage;

    /** 文件恢复时间 */
    private LocalDateTime restoreTime;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 最后更新时间 */
    private LocalDateTime updateTime;
}