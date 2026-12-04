package net.kick.bis.infrastructure.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import net.kick.bis.infrastructure.dao.po.AppConfigPO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;

/**
 * 应用配置表的 MyBatis-Plus Mapper。
 *
 * <p>配置表按主键单行读写；UPSERT 用 SQLite 的 ON CONFLICT，
 * 逻辑删除后再次写入会复用原行并恢复 deleted=0，避免主键冲突。
 */
@Mapper
public interface AppConfigMapper extends BaseMapper<AppConfigPO> {

    /**
     * 插入或更新配置项（逻辑删除的记录会被恢复）。
     *
     * @param po 配置行，createTime/updateTime 由 repository 显式传入
     * @return 受影响行数
     */
    @Insert("""
            INSERT INTO app_config (config_key, config_value, create_time, update_time, deleted)
            VALUES (#{configKey}, #{configValue}, #{createTime}, #{updateTime}, 0)
            ON CONFLICT(config_key) DO UPDATE SET
                config_value = excluded.config_value,
                update_time = excluded.update_time,
                deleted = 0
            """)
    int upsert(AppConfigPO po);
}
