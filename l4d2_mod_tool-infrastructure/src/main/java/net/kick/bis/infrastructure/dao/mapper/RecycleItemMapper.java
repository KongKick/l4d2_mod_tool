package net.kick.bis.infrastructure.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import net.kick.bis.infrastructure.dao.po.RecycleItemPO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;

/**
 * 回收站条目索引表的 MyBatis-Plus Mapper。
 *
 * <p>列表按 deleted_at 倒序查询；UPSERT 用 SQLite 的 ON CONFLICT，
 * 逻辑删除后同一 ID 再次写入会复用原行并恢复 deleted=0。
 */
@Mapper
public interface RecycleItemMapper extends BaseMapper<RecycleItemPO> {

    /**
     * 插入或更新条目索引（逻辑删除的记录会被恢复）。
     *
     * @param po 索引行，createTime/updateTime 由 repository 显式传入
     * @return 受影响行数
     */
    @Insert("""
            INSERT INTO recycle_item (id, kind, title, original_name, original_path, original_location,
                                      original_root, size_bytes, file_count, payload_dir, meta_json,
                                      deleted_at, create_time, update_time, deleted)
            VALUES (#{id}, #{kind}, #{title}, #{originalName}, #{originalPath}, #{originalLocation},
                    #{originalRoot}, #{sizeBytes}, #{fileCount}, #{payloadDir}, #{metaJson},
                    #{deletedAt}, #{createTime}, #{updateTime}, 0)
            ON CONFLICT(id) DO UPDATE SET
                kind = excluded.kind,
                title = excluded.title,
                original_name = excluded.original_name,
                original_path = excluded.original_path,
                original_location = excluded.original_location,
                original_root = excluded.original_root,
                size_bytes = excluded.size_bytes,
                file_count = excluded.file_count,
                payload_dir = excluded.payload_dir,
                meta_json = excluded.meta_json,
                deleted_at = excluded.deleted_at,
                update_time = excluded.update_time,
                deleted = 0
            """)
    int upsert(RecycleItemPO po);
}
