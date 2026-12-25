package net.kick.bis.domain.mod.adapter.repository;

import net.kick.bis.domain.mod.model.entity.ModEntity;
import net.kick.bis.domain.mod.model.valobj.ModMetaCache;

import java.util.List;

/**
 * Mod 元数据缓存仓储端口（domain 层）。
 *
 * <p>Mod 本体与启停状态仍以 addons 目录文件为准，本仓储只缓存 VPK 解析结果与文件绝对路径，
 * 避免每次列表请求都重新打开 VPK 读取 addoninfo。缓存键为小写文件名，
 * 是否可用由 {@link ModEntity#isMetaReusable} 按文件指纹判定；路径则随启停移动单独刷新。
 *
 * <p>实现位于 infrastructure，使用 SQLite 的 mod_meta 表。
 */
public interface IModMetaRepository {

    /**
     * 按文件名批量查询缓存。
     *
     * @param fileNames 文件名（小写）列表
     * @return 命中的缓存条目；未命中的文件不会出现在结果中
     * 副作用：只读 mod_meta 表
     */
    List<ModMetaCache> findMeta(List<String> fileNames);

    /**
     * 写入或更新单个实体的解析结果。
     *
     * @param entity 已挂载解析元数据的实体，元数据不能为空
     * 副作用：写入 mod_meta 表的一行
     */
    void upsertMeta(ModEntity entity);

    /**
     * 只更新文件绝对路径（启停移动文件后调用）。
     *
     * <p>移动不改变文件大小与修改时间，解析缓存仍有效，无需重新解析。
     *
     * @param fileName 文件名（保留原始大小写）
     * @param filePath 移动后的绝对路径
     * 副作用：更新 mod_meta 表中该行的 file_path 与 update_time
     */
    void updateMetaPath(String fileName, String filePath);

    /**
     * 同步禁用状态与文件绝对路径（启停或转移后调用）。
     *
     * <p>解析结果不变，只刷新状态镜像，避免整行重写。
     *
     * @param fileName 文件名（保留原始大小写）
     * @param filePath 移动后的绝对路径
     * @param disabled 是否位于 disabled 目录（true 表示禁用）
     * 副作用：更新 mod_meta 表中该行的 file_path、disabled 与 update_time
     */
    void updateMetaState(String fileName, String filePath, boolean disabled);

    /**
     * 删除某个文件的缓存（文件被删除时调用）。
     *
     * @param fileName 文件名（小写）
     * 副作用：逻辑删除 mod_meta 表的一行
     */
    void deleteMeta(String fileName);

    /**
     * 迁移缓存行到新文件名（文件被外部改名时调用）。
     *
     * <p>文件内容未变，解析结果仍然有效，只需换主键，避免改名后重新解析整个 VPK。
     *
     * @param oldFileName 原文件名（保留原始大小写）
     * @param newFileName 新文件名（保留原始大小写）
     * 副作用：改写 mod_meta 表的 file_name 主键
     */
    void renameMeta(String oldFileName, String newFileName);

    /**
     * 按原始快照整行恢复缓存（会话回滚补偿元数据时调用）。
     *
     * @param cache 写前捕获的缓存条目
     * 副作用：写入或覆盖 mod_meta 表中对应 file_name 的完整一行
     */
    void restoreMeta(ModMetaCache cache);

    /**
     * 清理不在当前文件列表中的缓存行，避免长期残留。
     *
     * @param keepFileNames 需要保留的文件名（小写）
     * 副作用：逻辑删除 mod_meta 表中的多余行
     */
    void deleteMetaExcept(List<String> keepFileNames);
}
