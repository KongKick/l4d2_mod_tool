package net.kick.bis.domain.agent.model.valobj;

/*
 * 文件职责：会话回滚时文件恢复结果的领域模型（计数 + 冲突/失败明细）。
 * 所属领域：agent。
 * 数据来源/去向：ToolFileBackupService 生成，ChatService 挂到 AiChatRewindResult，trigger 层转 DTO。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 文件级恢复结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiChatFileRestoreResult {

    /** 成功恢复原内容的文件数 */
    @Builder.Default
    private Integer restoredCount = 0;

    /** 成功删除原本不存在的 AI 新建文件数 */
    @Builder.Default
    private Integer deletedCount = 0;

    /** 因冲突/缺少备份被跳过的文件数 */
    @Builder.Default
    private Integer skippedCount = 0;

    /** 恢复失败的文件数 */
    @Builder.Default
    private Integer failedCount = 0;

    /** 恢复失败的元数据索引操作数 */
    @Builder.Default
    private Integer metadataFailedCount = 0;

    /** 已成功补偿的元数据索引操作数 */
    @Builder.Default
    private Integer metadataRestoredCount = 0;

    /** 无法恢复的不可逆工具调用次数 */
    @Builder.Default
    private Integer unsupportedCount = 0;

    /** 不可逆操作告警（明确告知用户哪些清理动作无法自动撤销） */
    @Builder.Default
    private List<String> warnings = new ArrayList<>();

    /** 冲突或失败明细 */
    @Builder.Default
    private List<Conflict> conflicts = new ArrayList<>();

    /** 整体错误信息（为空表示没有整体性错误） */
    private String errorMessage;

    /** 单个文件的恢复冲突/失败明细 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Conflict {
        /** 文件路径 */
        private String path;
        /** 原因 */
        private String reason;
    }

    /** 构造整体错误结果 */
    public static AiChatFileRestoreResult error(String errorMessage) {
        return AiChatFileRestoreResult.builder()
                .failedCount(1)
                .errorMessage(errorMessage)
                .build();
    }
}