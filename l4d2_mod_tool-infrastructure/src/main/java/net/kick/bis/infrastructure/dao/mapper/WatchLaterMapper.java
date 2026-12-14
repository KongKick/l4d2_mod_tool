package net.kick.bis.infrastructure.dao.mapper;

/*
 * 文件职责：稍后再看表的 MyBatis-Plus Mapper。
 * 所属层：infrastructure / dao。
 * 关键依赖：WatchLaterPO、MyBatis-Plus BaseMapper。
 * 数据流：WatchLaterRepositoryImpl → 本接口 → watch_later 表。
 */

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import net.kick.bis.infrastructure.dao.po.WatchLaterPO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;

/**
 * 稍后再看表的 Mapper。
 *
 * <p>普通读写直接使用 BaseMapper；新增/刷新快照用 SQLite 的 ON CONFLICT，
 * 已逻辑删除的同一 ID 再次加入会恢复原行。
 */
@Mapper
public interface WatchLaterMapper extends BaseMapper<WatchLaterPO> {

    /**
     * 插入或刷新一条快照。
     *
     * <p>故意不更新 added_at：重复加入同一物品只刷新标题/封面/统计与更新时间，
     * 列表顺序保持不变。create_time 也不更新，保留第一次加入的审计时间。
     *
     * @param po 条目，addedAt 与审计时间由 repository 显式传入
     * @return 受影响行数
     */
    @Insert("""
            INSERT INTO watch_later (published_file_id, title, preview_url, creator, file_type,
                                     views, subscriptions, favorited, added_at,
                                     create_time, update_time, deleted)
            VALUES (#{publishedFileId}, #{title}, #{previewUrl}, #{creator}, #{fileType},
                    #{views}, #{subscriptions}, #{favorited}, #{addedAt},
                    #{createTime}, #{updateTime}, 0)
            ON CONFLICT(published_file_id) DO UPDATE SET
                title = excluded.title,
                preview_url = excluded.preview_url,
                creator = excluded.creator,
                file_type = excluded.file_type,
                views = excluded.views,
                subscriptions = excluded.subscriptions,
                favorited = excluded.favorited,
                update_time = excluded.update_time,
                deleted = 0
            """)
    int upsert(WatchLaterPO po);
}