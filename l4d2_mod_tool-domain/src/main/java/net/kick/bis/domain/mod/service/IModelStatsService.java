package net.kick.bis.domain.mod.service;

import net.kick.bis.domain.mod.model.valobj.ModelStatsResult;

public interface IModelStatsService {

    /**
     * 扫描全部 Mod 的 VPK，用线程池并行解析模型并汇总顶点/三角面统计。
     *
     * @param addonDir addons 根目录
     * @return 汇总统计与逐 Mod 明细（按三角面数降序）；目录无效时由领域层抛 IllegalArgumentException
     * 异常：IllegalArgumentException（目录无效）；单个 VPK 解析失败只写入该条 message
     * 副作用：只读磁盘；临时创建线程池，结束时 shutdownNow 并等待最多 3 秒
     */
    ModelStatsResult scan(String addonDir);
}
