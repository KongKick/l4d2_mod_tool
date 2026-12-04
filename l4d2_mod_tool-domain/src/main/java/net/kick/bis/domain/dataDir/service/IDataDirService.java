package net.kick.bis.domain.dataDir.service;

import net.kick.bis.domain.dataDir.model.valobj.DataDirStatus;

import java.io.IOException;

/**
 * 数据目录管理：查询当前布局、登记目录切换请求、取消切换。
 *
 * <p>切换不能在运行期直接生效：SQLite 连接与日志文件都已按当前路径打开。
 * 因此本服务只登记请求，由下次启动的启动引导完成迁移与切换。
 */
public interface IDataDirService {

    /**
     * 当前数据目录状态。
     *
     * @return 路径、模式、占用体积与待生效请求
     * 副作用：只读目录（统计体积）
     */
    DataDirStatus status();

    /**
     * 登记切换请求：下次启动时把现有数据迁移到目标目录后切换。
     *
     * @param target 目标目录绝对路径；空串表示恢复默认目录
     * @throws IOException 写请求文件失败
     * @throws IllegalArgumentException 目标目录为空、与当前相同或不可写
     * 副作用：写默认目录下的 data-dir-pending.txt
     */
    void requestChange(String target) throws IOException;

    /**
     * 取消待生效的切换请求。
     *
     * @return 是否确实取消了请求
     * @throws IOException 删除请求文件失败
     */
    boolean cancelPendingChange() throws IOException;
}
