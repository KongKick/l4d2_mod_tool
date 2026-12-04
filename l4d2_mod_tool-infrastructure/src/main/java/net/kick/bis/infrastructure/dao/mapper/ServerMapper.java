package net.kick.bis.infrastructure.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import net.kick.bis.infrastructure.dao.po.ServerPO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;

/**
 * 收藏服务器表的 MyBatis-Plus Mapper。
 *
 * <p>排序由 repository 层通过显式列名 Wrapper 指定；
 * UPSERT 用 SQLite 的 ON CONFLICT，逻辑删除后同一 ID 再次保存会恢复原行。
 */
@Mapper
public interface ServerMapper extends BaseMapper<ServerPO> {

    /**
     * 插入或更新收藏（逻辑删除的记录会被恢复）。
     *
     * @param po 收藏行，createTime/updateTime 由 repository 显式传入
     * @return 受影响行数
     */
    @Insert("""
            INSERT INTO server (id, name, address, weight, create_time, update_time, deleted)
            VALUES (#{id}, #{name}, #{address}, #{weight}, #{createTime}, #{updateTime}, 0)
            ON CONFLICT(id) DO UPDATE SET
                name = excluded.name,
                address = excluded.address,
                weight = excluded.weight,
                update_time = excluded.update_time,
                deleted = 0
            """)
    int upsert(ServerPO po);
}
