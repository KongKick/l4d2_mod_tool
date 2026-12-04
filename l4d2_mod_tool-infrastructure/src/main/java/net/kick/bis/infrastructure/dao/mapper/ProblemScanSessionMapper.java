package net.kick.bis.infrastructure.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import net.kick.bis.infrastructure.dao.po.ProblemScanSessionPO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;

/**
 * 问题 Mod 排查会话主表的 MyBatis-Plus Mapper。
 *
 * <p>会话主键固定为 current，UPSERT 时恢复逻辑删除的行；
 * 不覆盖 started_at，保留首次开始时间。
 */
@Mapper
public interface ProblemScanSessionMapper extends BaseMapper<ProblemScanSessionPO> {

    /**
     * 插入或更新会话（逻辑删除的记录会被恢复）。
     *
     * @param po 会话行，createTime/updateTime 由 repository 显式传入
     * @return 受影响行数
     */
    @Insert("""
            INSERT INTO problem_scan_session
                (session_id, status, root_dir, round, suspicious_file_name, message, started_at, updated_at,
                 create_time, update_time, deleted)
            VALUES (#{sessionId}, #{status}, #{rootDir}, #{round}, #{suspiciousFileName}, #{message},
                    #{startedAt}, #{updatedAt}, #{createTime}, #{updateTime}, 0)
            ON CONFLICT(session_id) DO UPDATE SET
                status = excluded.status,
                root_dir = excluded.root_dir,
                round = excluded.round,
                suspicious_file_name = excluded.suspicious_file_name,
                message = excluded.message,
                started_at = excluded.started_at,
                updated_at = excluded.updated_at,
                update_time = excluded.update_time,
                deleted = 0
            """)
    int upsert(ProblemScanSessionPO po);
}
