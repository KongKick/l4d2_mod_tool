package net.kick.bis.domain.workshop.model.valobj;

/*
 * 文件职责：一次 Mod 更新检测的结果快照。
 * 所属领域：workshop。
 * 使用方：WorkshopUpdateService 返回给 Controller，再映射为 API DTO。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Mod 更新检测结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkshopUpdateResult {

    /** 是否真正执行了检测；开关关闭或没有候选 Mod 时为 false */
    private boolean checked;

    /** 参与检测的本地 Mod 数 */
    private int checkedCount;

    /** 需要更新的 Mod 数 */
    private int updateCount;

    /** 远端查不到或已下架的 Mod 数 */
    private int unavailableCount;

    /** 检测失败数；上游整体失败时等于候选数 */
    private int failedCount;

    /** 有更新的文件名 */
    @Builder.Default
    private List<String> files = new ArrayList<>();

    /** 检测完成时间，RFC3339 */
    private String checkedAt;

    /** 检测完成时间，epoch 毫秒；用于前端显示与配置回写 */
    private Long checkedAtMillis;

    /** 面向用户的说明；成功时可为空 */
    private String message;
}
