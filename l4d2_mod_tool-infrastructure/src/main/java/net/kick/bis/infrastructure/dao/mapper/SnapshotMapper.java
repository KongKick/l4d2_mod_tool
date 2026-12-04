package net.kick.bis.infrastructure.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import net.kick.bis.infrastructure.dao.po.SnapshotPO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 快照索引表的 MyBatis-Plus Mapper。
 *
 * <p>UPSERT 会刷新摘要字段并恢复逻辑删除行；批量清理用显式 IN 条件。
 */
@Mapper
public interface SnapshotMapper extends BaseMapper<SnapshotPO> {

    /**
     * 插入或更新快照索引（逻辑删除的记录会被恢复）。
     *
     * @param po 索引行，createTime/updateTime 由 repository 显式传入
     * @return 受影响行数
     */
    @Insert("""
            INSERT INTO snapshot
                (id, name, type, created_at, source_root, item_count, total_bytes, directory, has_addon_list,
                 create_time, update_time, deleted)
            VALUES (#{id}, #{name}, #{type}, #{createdAt}, #{sourceRoot}, #{itemCount}, #{totalBytes}, #{directory},
                    #{hasAddonList}, #{createTime}, #{updateTime}, 0)
            ON CONFLICT(id) DO UPDATE SET
                name = excluded.name,
                type = excluded.type,
                created_at = excluded.created_at,
                source_root = excluded.source_root,
                item_count = excluded.item_count,
                total_bytes = excluded.total_bytes,
                directory = excluded.directory,
                has_addon_list = excluded.has_addon_list,
                update_time = excluded.update_time,
                deleted = 0
            """)
    int upsert(SnapshotPO po);

    /**
     * 逻辑删除不在保留列表中的索引行。
     *
     * @param keep 需要保留的快照 ID（不能为空）
     * @param now  更新时间
     * @return 受影响行数
     */
    @Update("""
            <script>
            UPDATE snapshot SET deleted = 1, update_time = #{now}
            WHERE deleted = 0 AND id NOT IN
            <foreach collection="keep" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    int softDeleteExcept(@Param("keep") List<String> keep, @Param("now") LocalDateTime now);
}
