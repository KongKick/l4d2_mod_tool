package net.kick.bis.domain.maintenance.model.valobj;

/*
 * 文件职责：数据清理的执行结果（值对象）。
 * 所属领域：maintenance（数据清理）。
 * 关键依赖：无。
 * 数据来源/去向：由 MaintenanceService 清理后组装，交给 trigger 层 Converter。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 数据清理结果。
 *
 * <p>逐类汇总，便于提示「删了哪些、释放了多少」；某类失败不影响其它类继续清理。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MaintenanceCleanResult {

    /** 实际删除的条目数 */
    private long removedCount;

    /** 实际释放的字节数（数据库整理后才体现，可能小于扫描值） */
    private long freedBytes;

    /** 被清理的类别 key */
    @Builder.Default
    private List<String> cleanedCategories = new ArrayList<>();

    /** 失败项说明；全部成功时为空 */
    @Builder.Default
    private List<String> failures = new ArrayList<>();
}
