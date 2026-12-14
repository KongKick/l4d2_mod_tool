package net.kick.bis.domain.watchLater.service;

/*
 * 文件职责：稍后再看领域服务接口。
 * 所属层：domain / 领域层（service 端口）。
 * 关键依赖：WatchLaterItem。
 * 数据流：trigger 层 Controller → 本接口 → WatchLaterService → IWatchLaterRepository。
 */

import net.kick.bis.domain.watchLater.model.valobj.WatchLaterItem;

import java.util.List;

/**
 * 稍后再看业务入口。
 */
public interface IWatchLaterService {

    /**
     * 读取全部条目。
     *
     * @return 按加入时间倒序的列表
     */
    List<WatchLaterItem> list();

    /**
     * 加入稍后再看；已存在时只刷新快照与标题，保留原加入时间。
     *
     * @param item 待加入的快照，publishedFileId 必填
     * @return 保存后的条目
     * @throws IllegalArgumentException 工坊 ID 为空或不合法
     */
    WatchLaterItem add(WatchLaterItem item);

    /**
     * 移出稍后再看。
     *
     * @param publishedFileId 工坊物品 ID
     * @return true；条目不存在时也返回 true（幂等）
     * @throws IllegalArgumentException 工坊 ID 为空或不合法
     */
    boolean remove(String publishedFileId);

    /**
     * 清空稍后再看。
     *
     * @return 移出的条数
     */
    int clear();
}