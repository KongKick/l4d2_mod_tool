package net.kick.bis.domain.agent.service.armory.mcp.server.recycleBinMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：回收站恢复计划视图（只读预检结果），逐条项目最多返回 100 条。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 回收站恢复计划。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpRecycleRestorePlan {

    /** 恢复目标根目录 */
    private String targetRoot;
    /** 是否存在冲突 */
    private boolean hasConflict;
    /** 可恢复条目数 */
    private int restorableCount;
    /** 冲突条目数 */
    private int conflictCount;
    /** 不可恢复条目数 */
    private int blockedCount;
    /** 计划明细总数 */
    private int itemsTotal;
    /** 明细是否被截断（最多返回 100 条） */
    private boolean itemsTruncated;
    /** 逐条计划 */
    @Builder.Default
    private List<PlanItem> items = new ArrayList<>();

    /** 单个条目的恢复计划。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlanItem {
        /** 条目 ID */
        private String id;
        /** 类型：mod / snapshot / backup */
        private String kind;
        /** 展示名称 */
        private String title;
        /** 计划恢复到的目标绝对路径 */
        private String targetPath;
        /** 是否与现有文件冲突 */
        private boolean conflict;
        /** 是否可恢复；false 时 detail 说明原因 */
        private boolean restorable;
        /** 冲突或阻断原因 */
        private String detail;
    }
}