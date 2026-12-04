package net.kick.bis.infrastructure.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import net.kick.bis.infrastructure.dao.po.ProblemScanItemPO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 问题 Mod 排查明细表的 MyBatis-Plus Mapper。
 *
 * <p>保存会话时先整体软删旧明细，再批量插入新明细，避免按主键逐条比对。
 */
@Mapper
public interface ProblemScanItemMapper extends BaseMapper<ProblemScanItemPO> {

    /**
     * 读取某个会话的全部明细（按集合类型与顺序排列）。
     *
     * @param sessionId 会话 ID
     * @return 明细列表，无数据时返回空列表
     */
    @Select("""
            SELECT * FROM problem_scan_item
            WHERE session_id = #{sessionId} AND deleted = 0
            ORDER BY list_type ASC, sort_no ASC
            """)
    List<ProblemScanItemPO> findBySession(@Param("sessionId") String sessionId);

    /**
     * 把某个会话的全部明细标记为已删除。
     *
     * @param sessionId  会话 ID
     * @param updateTime 更新时间
     * @return 受影响行数
     */
    @Update("""
            UPDATE problem_scan_item SET deleted = 1, update_time = #{updateTime}
            WHERE session_id = #{sessionId} AND deleted = 0
            """)
    int softDeleteBySession(@Param("sessionId") String sessionId, @Param("updateTime") LocalDateTime updateTime);
}
