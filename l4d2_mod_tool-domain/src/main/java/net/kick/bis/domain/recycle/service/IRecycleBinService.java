package net.kick.bis.domain.recycle.service;

import net.kick.bis.domain.recycle.model.valobj.RecycleItemDetail;
import net.kick.bis.domain.recycle.model.valobj.RecycleItemSummary;
import net.kick.bis.domain.recycle.model.valobj.RecycleRestorePlan;
import net.kick.bis.domain.recycle.model.valobj.RecycleRestoreResult;
import net.kick.bis.types.enums.RecycleConflictStrategyEnum;
import net.kick.bis.types.enums.RecycleKindEnum;
import net.kick.bis.types.enums.RecycleSortEnum;

import java.io.IOException;
import java.util.List;

/**
 * 回收站：两阶段删除的领域服务。
 *
 * <p>第一次删除只把数据移入回收站并记清单，可随时恢复；只有彻底删除才释放磁盘。
 * 条目本体存放在数据目录的 recycle/ 下，SQLite 只做列表索引。
 */
public interface IRecycleBinService {

    /**
     * 回收站根目录（不保证已存在）。
     *
     * @return 数据目录下的 recycle 目录
     */
    java.nio.file.Path recycleRoot();

    /**
     * 列出回收站条目（按删除时间倒序）。
     *
     * @param kind 类型过滤；null 表示全部
     * @return 条目摘要；目录缺失的条目标记 corrupt
     * 副作用：只读索引，必要时按目录重建
     */
    List<RecycleItemSummary> list(RecycleKindEnum kind);

    /**
     * 列出回收站条目，并按指定字段与方向排序。
     *
     * @param kind      类型过滤；null 表示全部
     * @param sort      排序字段：文件名 / 名称 / 创建时间 / 更新时间；null 按创建时间
     * @param ascending true 正序 / false 倒序；时间缺失的记录固定排最后
     * @return 排序后的条目摘要；目录缺失的条目标记 corrupt
     * 副作用：只读索引，必要时按目录重建
     */
    List<RecycleItemSummary> list(RecycleKindEnum kind, RecycleSortEnum sort, boolean ascending);

    /**
     * 读取单个条目详情：基础信息来自索引，专属数据来自条目目录下的 manifest.json。
     *
     * @param id 条目 ID
     * @return 详情；清单缺失时 manifest 为 null，仅返回基础信息
     * @throws IllegalArgumentException ID 为空或条目不存在
     * 副作用：只读索引与清单；必要时按目录兜底
     */
    RecycleItemDetail detail(String id);

    /**
     * 把 Mod 移入回收站：移动 VPK 与同名伴随文件，记录标签、隐藏状态与 addonlist 位置，
     * 并清理在线索引。创意工坊文件同样允许。
     *
     * @param addonDir addons 目录绝对路径
     * @param fileName Mod 文件名（仅 base name，必须 .vpk 结尾）
     * @param filePath 文件绝对路径；根目录与 workshop 可能存在同名文件，按路径精确定位可避免删错；
     *                 为空时退回按文件名查找（root → disabled → workshop）
     * @throws IllegalArgumentException 目录无效、文件名非法或路径越界
     * @throws IOException              文件不存在、移动或清单写入失败
     * 副作用：移动磁盘文件；清理 mod_tag、mod_meta 与 addonlist.txt；写回收站索引
     */
    void trashMod(String addonDir, String fileName, String filePath) throws IOException;

    /**
     * 把快照移入回收站：整体移动快照目录。
     *
     * @param snapshotId 快照 ID
     * @throws IllegalArgumentException 快照不存在或 ID 非法
     * @throws IOException              移动或清单写入失败
     * 副作用：移动快照目录；删除 snapshot 索引；写回收站索引
     */
    void trashSnapshot(String snapshotId) throws IOException;

    /**
     * 生成恢复计划：只比对目标位置，不修改磁盘。
     *
     * @param ids             条目 ID 列表
     * @param targetRoot      自定义恢复目录；null 表示还原到原位置
     * @return 逐条计划与冲突统计
     * @throws IOException 读取清单失败
     */
    RecycleRestorePlan plan(List<String> ids, String targetRoot) throws IOException;

    /**
     * 执行恢复：按策略处理冲突，逐条独立，已成功的不回滚。
     *
     * @param ids        条目 ID 列表
     * @param targetRoot 自定义恢复目录；null 表示还原到原位置
     * @param strategy   冲突策略
     * @return 恢复统计与逐条消息
     * @throws IOException 读写失败
     */
    RecycleRestoreResult restore(List<String> ids, String targetRoot,
                                 RecycleConflictStrategyEnum strategy) throws IOException;

    /**
     * 彻底删除指定条目：删除条目目录与索引，不可恢复。
     *
     * @param ids 条目 ID 列表
     * @return 实际删除的条目数
     * @throws IOException 删除目录失败
     */
    int purge(List<String> ids) throws IOException;

    /**
     * 清空回收站：删除全部条目目录与索引。
     *
     * @return 实际删除的条目数
     * @throws IOException 删除目录失败
     */
    int purgeAll() throws IOException;

    /**
     * 清理超过保留天数的条目。
     *
     * @param retentionDays 保留天数；小于等于 0 表示不自动清理
     * @return 实际删除的条目数
     * @throws IOException 删除目录失败
     * 副作用：永久删除过期条目目录与索引
     */
    int purgeExpired(int retentionDays) throws IOException;
}
