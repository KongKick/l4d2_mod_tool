package net.kick.bis.infrastructure.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import net.kick.bis.infrastructure.dao.po.ModTagPO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

/**
 * Mod 标签主表的 MyBatis-Plus Mapper。
 *
 * <p>UPSERT 用 SQLite 的 ON CONFLICT，逻辑删除后重新设置标签会复用原行并恢复 deleted=0。
 */
@Mapper
public interface ModTagMapper extends BaseMapper<ModTagPO> {

    /**
     * 插入或更新一级标签（逻辑删除的记录会被恢复）。
     *
     * @param po 标签行，createTime/updateTime 由 repository 显式传入
     * @return 受影响行数
     */
    @Insert("""
            INSERT INTO mod_tag (file_name, primary_tag, hidden, create_time, update_time, deleted)
            VALUES (#{fileName}, #{primaryTag}, #{hidden}, #{createTime}, #{updateTime}, 0)
            ON CONFLICT(file_name) DO UPDATE SET
                primary_tag = excluded.primary_tag,
                hidden = excluded.hidden,
                update_time = excluded.update_time,
                deleted = 0
            """)
    int upsert(ModTagPO po);

    /**
     * 重命名索引主键：文件改名后把标签与隐藏状态跟到新文件名。
     *
     * @param oldFileName 旧文件名（小写）
     * @param newFileName 新文件名（小写）
     * @param updateTime  更新时间
     * @return 受影响行数
     */
    @Update("""
            UPDATE mod_tag SET file_name = #{newFileName}, update_time = #{updateTime}
            WHERE file_name = #{oldFileName}
            """)
    int renameFileName(@Param("oldFileName") String oldFileName,
                       @Param("newFileName") String newFileName,
                       @Param("updateTime") LocalDateTime updateTime);

    /**
     * 物理删除指定文件的索引行。
     *
     * <p>用于改名时清理目标文件名残留的软删行，避免主键冲突。
     *
     * @param fileName 文件名（小写）
     * @return 受影响行数
     */
    @Delete("DELETE FROM mod_tag WHERE file_name = #{fileName}")
    int purgeByFileName(@Param("fileName") String fileName);
}
