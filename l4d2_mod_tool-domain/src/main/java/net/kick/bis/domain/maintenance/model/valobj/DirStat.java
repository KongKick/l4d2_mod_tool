package net.kick.bis.domain.maintenance.model.valobj;

/*
 * 文件职责：目录扫描结果（值对象），记录条目数与字节数。
 * 所属领域：maintenance。
 * 关键依赖：无。
 * 数据来源/去向：由目录端口返回，供 MaintenanceService 汇总成类别。
 */

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 目录扫描结果。
 *
 * <p>count 的语义随调用方而定：下载临时目录里是文件数，快照临时残留里是目录数。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DirStat {

    /** 条目数 */
    private long count;

    /** 总字节数 */
    private long bytes;

    /** 空结果：结构与数量都为 0 */
    public static DirStat empty() {
        return new DirStat(0L, 0L);
    }
}
