package net.kick.bis.domain.maintenance.service;

/*
 * 文件职责：数据清理领域服务接口：扫描可清理残留、按类别清理。
 * 所属领域：maintenance。
 * 关键依赖：MaintenanceScanResult / MaintenanceCleanResult。
 */

import net.kick.bis.domain.maintenance.model.valobj.MaintenanceCleanResult;
import net.kick.bis.domain.maintenance.model.valobj.MaintenanceScanResult;

import java.util.List;

/**
 * 数据目录清理服务。
 *
 * <p>只清理「确定无用」的数据，任何可能还有用的内容（回收站里可恢复的条目、正式快照）
 * 都不在本服务范围内：回收站清理请用回收站页，快照请用快照页。
 */
public interface IMaintenanceService {

    /**
     * 扫描可清理的残留。
     *
     * @return 分类汇总；不修改任何数据
     * 副作用：只读数据库与数据目录
     */
    MaintenanceScanResult scan();

    /**
     * 按类别清理。
     *
     * @param categories 要清理的类别 key；传入未知 key 会被忽略
     * @return 逐类清理结果；某类失败不影响其它类
     * 副作用：物理删除数据库行、VACUUM、删除临时目录文件
     */
    MaintenanceCleanResult clean(List<String> categories);
}
