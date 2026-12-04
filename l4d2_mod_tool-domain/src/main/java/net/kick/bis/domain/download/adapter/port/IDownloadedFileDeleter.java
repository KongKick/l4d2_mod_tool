package net.kick.bis.domain.download.adapter.port;

/*
 * 文件职责：下载文件删除器扩展点（按来源分派的策略）。
 * 所属领域：download。
 * 关键依赖：DownloadDeleteContext。
 * 使用方：DownloadService 按 DownloadSourceEnum 选择实现；新增来源只需新增一个实现类。
 */

import net.kick.bis.domain.download.model.valobj.DownloadDeleteContext;
import net.kick.bis.domain.download.model.valobj.DownloadDeleteResult;
import net.kick.bis.types.enums.DownloadSourceEnum;

/**
 * 下载文件删除器。
 *
 * <p>公共下载模块下不同来源的删除语义不同：工坊 Mod 属于用户资产，应移入回收站；
 * 直链等临时产物可以直接删除。把差异收敛到各自实现，服务层只做分派。
 */
public interface IDownloadedFileDeleter {

    /**
     * 本实现负责的来源类型。
     *
     * @return 来源枚举
     */
    DownloadSourceEnum source();

    /**
     * 处理删除请求。
     *
     * @param context 删除上下文（已定位到的文件 + 任务信息）
     * @return 删除结果
     * 副作用：移动或删除磁盘文件；具体由实现决定
     */
    DownloadDeleteResult delete(DownloadDeleteContext context);
}
