package net.kick.bis.infrastructure.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import net.kick.bis.infrastructure.dao.po.RecentServerPO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;

/**
 * 最近连接记录表的 MyBatis-Plus Mapper。
 *
 * <p>地址主键为 COLLATE NOCASE，按主键读写即大小写不敏感；
 * UPSERT 用 SQLite 的 ON CONFLICT，逻辑删除后再次连接同一地址会恢复原行。
 */
@Mapper
public interface RecentServerMapper extends BaseMapper<RecentServerPO> {

    /**
     * 插入或更新最近连接（逻辑删除的记录会被恢复）。
     *
     * @param po 最近连接行，createTime/updateTime 由 repository 显式传入
     * @return 受影响行数
     */
    @Insert("""
            INSERT INTO recent_server (address, name, last_connected_at, create_time, update_time, deleted)
            VALUES (#{address}, #{name}, #{lastConnectedAt}, #{createTime}, #{updateTime}, 0)
            ON CONFLICT(address) DO UPDATE SET
                name = excluded.name,
                last_connected_at = excluded.last_connected_at,
                update_time = excluded.update_time,
                deleted = 0
            """)
    int upsert(RecentServerPO po);
}
