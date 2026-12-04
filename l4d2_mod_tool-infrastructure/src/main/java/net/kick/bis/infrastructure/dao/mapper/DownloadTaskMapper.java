package net.kick.bis.infrastructure.dao.mapper;

/*
 * 文件职责：通用下载任务表（download_task）的 MyBatis-Plus Mapper。
 * 所属层：infrastructure 持久化层。
 * 关键依赖：DownloadTaskPO。
 * 数据来源/去向：由 DownloadTaskRepositoryImpl 调用；UPSERT 刷新全部可变字段并恢复逻辑删除行。
 */

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import net.kick.bis.infrastructure.dao.po.DownloadTaskPO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 通用下载任务表的 MyBatis-Plus Mapper。
 *
 * <p>任务状态频繁变化，UPSERT 时刷新全部可变字段并恢复逻辑删除行。
 */
@Mapper
public interface DownloadTaskMapper extends BaseMapper<DownloadTaskPO> {

    /**
     * 插入或更新任务（逻辑删除的记录会被恢复）。
     *
     * @param po 任务行，createTime/updateTime 由 repository 显式传入
     * @return 受影响行数
     */
    @Insert("""
            INSERT INTO download_task
                (id, source, source_id, title, file_url, filename, save_dir, file_path, file_last_modified,
                 expected_size, cleanup_pattern, status, progress, total_bytes, downloaded_bytes,
                 speed_bytes_per_sec, error, created_at_millis, created_at, create_time, update_time, deleted)
            VALUES (#{id}, #{source}, #{sourceId}, #{title}, #{fileUrl}, #{filename}, #{saveDir}, #{filePath},
                    #{fileLastModified}, #{expectedSize}, #{cleanupPattern}, #{status}, #{progress}, #{totalBytes},
                    #{downloadedBytes}, #{speedBytesPerSec}, #{error}, #{createdAtMillis}, #{createdAt},
                    #{createTime}, #{updateTime}, 0)
            ON CONFLICT(id) DO UPDATE SET
                file_path = excluded.file_path,
                file_last_modified = excluded.file_last_modified,
                status = excluded.status,
                progress = excluded.progress,
                total_bytes = excluded.total_bytes,
                downloaded_bytes = excluded.downloaded_bytes,
                speed_bytes_per_sec = excluded.speed_bytes_per_sec,
                error = excluded.error,
                update_time = excluded.update_time,
                deleted = 0
            """)
    int upsert(DownloadTaskPO po);

    /**
     * 只清空文件路径与时间戳，把任务标记为「文件已删除」，保留记录。
     *
     * @param id     任务 ID
     * @param now    更新时间，由 repository 显式传入（自定义 SQL 不经过 MetaObjectHandler）
     * @return 受影响行数
     */
    @Update("""
            UPDATE download_task
            SET file_path = NULL, file_last_modified = NULL, update_time = #{now}
            WHERE id = #{id} AND deleted = 0
            """)
    int clearFile(@Param("id") String id, @Param("now") String now);
}
