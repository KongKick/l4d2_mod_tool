package net.kick.bis.domain.recycle.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.RecycleKindEnum;

import java.util.ArrayList;
import java.util.List;

/**
 * 回收站恢复计划：只计算目标位置与冲突，不修改磁盘。
 *
 * <p>前端据此在冲突弹窗中一次性选择处理策略（跳过 / 覆盖 / 改名）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecycleRestorePlan {

    /** 逐条结果 */
    @Builder.Default
    private List<PlanItem> items = new ArrayList<>();

    /** 恢复目标根目录：Mod 为 addons 根目录，快照为快照根目录 */
    private String targetRoot;

    /** 是否存在冲突 */
    private boolean hasConflict;

    /** 可恢复的条目数 */
    private int restorableCount;

    /** 冲突的条目数 */
    private int conflictCount;

    /** 冲突不可恢复的条目数（如文件缺失、原目录失效） */
    private int blockedCount;

    /** 单个条目的计划。 */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlanItem {
        /** 条目 ID */
        private String id;
        /** 类型 */
        private RecycleKindEnum kind;
        /** 展示名称 */
        private String title;
        /** 计划恢复到的目标绝对路径 */
        private String targetPath;
        /** 是否与现有文件冲突 */
        private boolean conflict;
        /** 是否可恢复；false 时 detail 说明原因 */
        private boolean restorable;
        /** 说明：冲突原因或阻断原因 */
        private String detail;
    }
}
