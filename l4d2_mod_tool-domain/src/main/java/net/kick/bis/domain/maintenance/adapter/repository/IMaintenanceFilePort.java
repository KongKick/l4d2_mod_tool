package net.kick.bis.domain.maintenance.adapter.repository;

/*
 * 文件职责：数据清理需要的目录操作端口（domain 层定义）。
 * 所属领域：maintenance。
 * 关键依赖：无。
 * 数据来源/去向：由 infrastructure 实现，统计并清理数据目录下的残留文件。
 */

import net.kick.bis.domain.maintenance.model.valobj.DirStat;

/**
 * 数据目录残留清理端口。
 *
 * <p>只处理「明确属于临时 / 已废弃」的目录内容，绝不触碰快照、回收站、备份等业务数据：
 * <ul>
 *   <li>download-temp：下载中途失败留下的 .part，正常结束会被删除</li>
 *   <li>snapshots 下的 .creating- / .staging- / .restore-backup-：快照创建的临时目录</li>
 * </ul>
 */
public interface IMaintenanceFilePort {

    /**
     * 统计下载临时目录的残留。
     *
     * @return 文件数与总字节；目录不存在时都为 0
     */
    DirStat scanDownloadTemp();

    /**
     * 清空下载临时目录中的残留文件。
     *
     * @return 删除的文件数
     * 副作用：删除 download-temp 下的普通文件（保留目录本身）
     */
    int cleanDownloadTemp();

    /**
     * 统计快照目录下的临时残留（.creating- / .staging- / .restore-backup- 前缀目录）。
     *
     * @return 目录数与总字节
     */
    DirStat scanSnapshotTemp();

    /**
     * 删除快照目录下的临时残留。
     *
     * @return 删除的目录数
     * 副作用：递归删除这些临时目录，不影响正式快照
     */
    int cleanSnapshotTemp();
}
