package net.kick.bis.domain.watchLater.adapter.repository;

/*
 * 文件职责：稍后再看仓储接口，定义领域层需要的持久化能力。
 * 所属层：domain / 领域层（adapter.repository 端口），实现放在 infrastructure 层。
 * 关键依赖：WatchLaterItem。
 * 数据流：WatchLaterService → 本接口 → SQLite watch_later 表（逻辑删除）。
 */

import net.kick.bis.domain.watchLater.model.valobj.WatchLaterItem;

import java.util.List;

/**
 * 稍后再看仓储。
 *
 * <p>只提供整表读取与按主键写入/删除：单机桌面场景条目量小（几十到几百），
 * 一次全量读取即可，不做分页与模糊查询。
 */
public interface IWatchLaterRepository {

    /**
     * 读取全部未删除条目。
     *
     * @return 按加入时间倒序的列表；没有数据时返回空列表
     */
    List<WatchLaterItem> findAll();

    /**
     * 按工坊 ID 查询单条。
     *
     * @param publishedFileId 工坊物品 ID
     * @return 未删除的条目；不存在返回 null
     */
    WatchLaterItem findByPublishedFileId(String publishedFileId);

    /**
     * 新增或更新一条快照（逻辑删除过的记录会被恢复）。
     *
     * @param item 条目；addedAt 由调用方决定，已存在时不会被覆盖
     */
    void upsert(WatchLaterItem item);

    /**
     * 按工坊 ID 移出（逻辑删除）。
     *
     * @param publishedFileId 工坊物品 ID
     */
    void delete(String publishedFileId);

    /**
     * 清空全部。
     *
     * @return 实际移出的条数
     */
    int deleteAll();
}