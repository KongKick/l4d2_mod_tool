package net.kick.bis.infrastructure.dao.po;

/*
 * 文件职责：ai_chat_tool_backup（智能体工具文件备份表）的持久化对象。
 * 所属层：infrastructure / dao.po。
 * 数据流：AiChatToolBackupRepositoryImpl ↔ 本 PO ↔ ai_chat_tool_backup 表。
 * 结构说明：create_time / update_time / deleted 复用 BasePO；一行 = 一次写工具调用前对单个目标文件的快照。
 */

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * 智能体工具文件备份表（ai_chat_tool_backup）的持久化对象。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@TableName("ai_chat_tool_backup")
public class AiChatToolBackupPO extends BasePO {

    /** 备份记录 ID（UUID） */
    @TableId(value = "id", type = IdType.INPUT)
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

    /** 写前快照相对路径（相对 backups/agent 目录） */
    private String backupRelPath;

    /** 写前目标是否存在 */
    private Boolean existedBefore;

    /** 写前文件大小 */
    private Long fileSize;

    /** 写前内容 SHA-256 */
    private String beforeSha256;

    /** 工具执行后内容 SHA-256 */
    private String afterSha256;

    /** 工具执行后文件大小 */
    private Long afterSize;

    /** 工具执行后目标是否存在 */
    private Boolean afterExisted;

    /** 记录类型：file / metadata / unsupported */
    private String effectKind;

    /** 执行前元数据快照 JSON（effect_kind=metadata） */
    private String metadataBeforeJson;

    /** 执行后补充信息 JSON（effect_kind=metadata） */
    private String metadataAfterJson;

    /** 状态 */
    private String status;

    /** 错误信息 */
    private String errorMessage;

    /** 文件恢复时间 */
    private LocalDateTime restoreTime;
}