package net.kick.bis.infrastructure.dao.mapper;

import net.kick.bis.infrastructure.dao.po.ModTagSecondaryPO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Mod 二级标签表的 MyBatis-Plus Mapper。
 *
 * <p>子表没有单列主键，不使用 BaseMapper：读、整体软删、单条 UPSERT 都用显式 SQL，
 * 既避免 Lambda Wrapper 的反射问题，也避免「先查再写」在逻辑删除下撞联合主键。
 */
@Mapper
public interface ModTagSecondaryMapper {

    /**
     * 查询某个 Mod 当前生效的二级标签（按 sort_no 升序）。
     *
     * @param fileName Mod 文件名（小写）
     * @return 标签值列表，无数据时返回空列表
     */
    @Select("""
            SELECT tag FROM mod_tag_secondary
            WHERE file_name = #{fileName} AND deleted = 0
            ORDER BY sort_no ASC
            """)
    List<String> findTags(@Param("fileName") String fileName);

    /**
     * 把某个 Mod 的全部二级标签标记为已删除。
     *
     * <p>保存标签时先整体软删、再逐条 UPSERT 恢复，避免动态 IN 条件。
     *
     * @param fileName   Mod 文件名（小写）
     * @param updateTime 更新时间
     * @return 受影响行数
     */
    @Update("""
            UPDATE mod_tag_secondary SET deleted = 1, update_time = #{updateTime}
            WHERE file_name = #{fileName} AND deleted = 0
            """)
    int softDeleteByFileName(@Param("fileName") String fileName, @Param("updateTime") LocalDateTime updateTime);

    /**
     * 插入或恢复某个二级标签（逻辑删除的记录会被恢复）。
     *
     * @param po 标签行，createTime/updateTime 由 repository 显式传入
     * @return 受影响行数
     */
    @Insert("""
            INSERT INTO mod_tag_secondary (file_name, tag, sort_no, create_time, update_time, deleted)
            VALUES (#{fileName}, #{tag}, #{sortNo}, #{createTime}, #{updateTime}, 0)
            ON CONFLICT(file_name, tag) DO UPDATE SET
                sort_no = excluded.sort_no,
                update_time = excluded.update_time,
                deleted = 0
            """)
    int upsert(ModTagSecondaryPO po);

    /**
     * 重命名二级标签所属文件：文件改名后标签跟随到新文件名。
     *
     * @param oldFileName 旧文件名（小写）
     * @param newFileName 新文件名（小写）
     * @param updateTime  更新时间
     * @return 受影响行数
     */
    @Update("""
            UPDATE mod_tag_secondary SET file_name = #{newFileName}, update_time = #{updateTime}
            WHERE file_name = #{oldFileName}
            """)
    int renameFileName(@Param("oldFileName") String oldFileName,
                       @Param("newFileName") String newFileName,
                       @Param("updateTime") LocalDateTime updateTime);

    /**
     * 物理删除指定文件的全部二级标签行。
     *
     * <p>用于改名时清理目标文件名残留的软删行，避免联合主键冲突。
     *
     * @param fileName 文件名（小写）
     * @return 受影响行数
     */
    @Delete("DELETE FROM mod_tag_secondary WHERE file_name = #{fileName}")
    int purgeByFileName(@Param("fileName") String fileName);
}
