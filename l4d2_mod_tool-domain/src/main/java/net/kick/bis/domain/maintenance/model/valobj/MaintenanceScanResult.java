package net.kick.bis.domain.maintenance.model.valobj;

/*
 * 文件职责：数据清理的扫描结果与清理结果（值对象）。
 * 所属领域：maintenance（数据清理）。
 * 关键依赖：MaintenanceCategory。
 * 数据来源/去向：扫描结果交给设置页展示；清理结果用于提示用户删了多少。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 数据清理扫描结果。
 *
 * <p>只统计「确定无用」的残留：逻辑删除的数据库行、回收站条目、下载残留与临时目录。
 * 不统计仍在使用的数据，避免用户误以为这些都是垃圾。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MaintenanceScanResult {

    /** 各个可清理类别；顺序即前端展示顺序 */
    @Builder.Default
    private List<MaintenanceCategory> categories = new ArrayList<>();

    /** 合计可释放字节数（不含不占磁盘的数据库记录） */
    private long totalBytes;

    /** 合计条目数 */
    private long totalCount;
}
