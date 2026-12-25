package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 嵌套 DTO。
 * 职责：承载会话回滚时按写前快照恢复文件的结果摘要与冲突明细。
 * 使用方：RewindChatSessionResponseDTO#fileRestore。
 */

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 会话回滚的文件恢复结果。
 */
@Data
public class RewindFileRestoreDTO {

    /** 成功恢复的原文件数（覆盖写回写前快照） */
    private Integer restoredCount = 0;

    /** 成功删除的 AI 新建文件数 */
    private Integer deletedCount = 0;

    /** 因冲突而跳过恢复的文件数 */
    private Integer skippedCount = 0;

    /** 恢复失败的文件数 */
    private Integer failedCount = 0;

    /** 恢复失败的元数据索引操作数 */
    private Integer metadataFailedCount = 0;

    /** 已成功补偿的元数据索引操作数 */
    private Integer metadataRestoredCount = 0;

    /** 无法恢复的不可逆工具调用次数 */
    private Integer unsupportedCount = 0;

    /** 不可逆操作告警 */
    private List<String> warnings = new ArrayList<>();

    /** 冲突明细 */
    private List<FileRestoreConflictDTO> conflicts = new ArrayList<>();

    /** 整体级错误（例如恢复过程抛出异常），正常为空 */
    private String errorMessage;
}