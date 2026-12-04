package net.kick.bis.domain.recycle.adapter.repository;

import net.kick.bis.domain.recycle.model.valobj.RecycleItemSummary;

import java.util.List;

/**
 * 回收站索引仓储端口（domain 层）。
 *
 * <p>条目本体与 manifest.json 始终在回收站目录，本仓储只索引摘要信息，
 * 让列表不必逐目录读清单；索引缺失时由服务层按目录重建。
 */
public interface IRecycleItemRepository {

    /**
     * 查询全部条目索引。
     *
     * @return 按删除时间倒序的列表，无数据时返回空列表
     * 副作用：只读 recycle_item 表
     */
    List<RecycleItemSummary> findAll();

    /**
     * 按 ID 查询条目索引。
     *
     * @param id 条目 ID
     * @return 条目；不存在返回 null
     * 副作用：只读 recycle_item 表
     */
    RecycleItemSummary findById(String id);

    /**
     * 写入或更新条目索引。
     *
     * @param summary 条目摘要，id 必填
     * 副作用：写入 recycle_item 表的一行
     */
    void upsert(RecycleItemSummary summary);

    /**
     * 逻辑删除条目索引。
     *
     * @param id 条目 ID
     * 副作用：逻辑删除 recycle_item 表的一行
     */
    void delete(String id);

    /**
     * 逻辑删除全部条目索引（清空回收站时使用）。
     *
     * 副作用：逻辑删除 recycle_item 表所有行
     */
    void deleteAll();
}
