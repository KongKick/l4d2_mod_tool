package net.kick.bis.domain.maintenance.adapter.repository;

/*
 * 文件职责：数据清理需要的数据库操作端口（domain 层定义）。
 * 所属领域：maintenance。
 * 关键依赖：无。
 * 数据来源/去向：由 infrastructure 用 JdbcTemplate 实现；只做「统计逻辑删除行、物理清除、压缩库」。
 */

import java.util.List;
import java.util.Map;

/**
 * 数据清理的数据库端口。
 *
 * <p>业务表统一用 {@code deleted=1} 做逻辑删除，行会长期留在库里；这里负责把它们真正删掉，
 * 并在删除后执行 VACUUM 让 SQLite 文件真正变小。
 */
public interface IMaintenanceRepository {

    /**
     * 统计各业务表中逻辑删除的行数。
     *
     * @return 表名 → 行数；无逻辑删除记录的表不出现在结果中
     * 副作用：只读各业务表
     */
    Map<String, Long> countLogicalDeletedByTable();

    /**
     * 物理删除全部逻辑删除的行。
     *
     * @return 实际删除的总行数
     * 副作用：DELETE 各业务表中 deleted=1 的行
     */
    int purgeLogicalDeleted();

    /**
     * 压缩数据库文件，把删除后的空闲页归还给磁盘。
     *
     * @return 压缩前的文件字节数；无法获取时返回 0
     * 副作用：执行 VACUUM，会短暂锁库
     */
    long compact();

    /**
     * 数据库文件当前字节数。
     *
     * @return 文件大小；获取失败返回 0
     */
    long databaseBytes();

    /**
     * 业务表清单（用于前端展示统计明细时按表名说明）。
     *
     * @return 表名列表
     */
    List<String> tables();
}
