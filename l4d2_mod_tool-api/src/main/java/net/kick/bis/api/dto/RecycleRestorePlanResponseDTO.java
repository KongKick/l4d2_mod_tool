package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：回收站恢复计划与结果的响应体。
 * 使用方：trigger 层 RecycleController。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 回收站恢复计划响应
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecycleRestorePlanResponseDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 逐条计划 */
    @Builder.Default
    private List<PlanItem> items = new ArrayList<>();

    /** 恢复目标根目录 */
    private String targetRoot;

    /** 是否存在冲突 */
    private Boolean hasConflict;

    /** 可恢复条目数 */
    private Integer restorableCount;

    /** 冲突条目数 */
    private Integer conflictCount;

    /** 阻断条目数 */
    private Integer blockedCount;

    /** 单条计划 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlanItem implements Serializable {
        private static final long serialVersionUID = 1L;
        private String id;
        private String kind;
        private String title;
        private String targetPath;
        private Boolean conflict;
        private Boolean restorable;
        private String detail;
    }
}
