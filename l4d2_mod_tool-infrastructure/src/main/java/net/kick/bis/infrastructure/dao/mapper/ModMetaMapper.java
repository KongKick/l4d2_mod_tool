package net.kick.bis.infrastructure.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import net.kick.bis.infrastructure.dao.po.ModMetaPO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Mod 元数据缓存表的 MyBatis-Plus Mapper。
 *
 * <p>批量清理用显式 SQL 拼接 IN 条件，避免 Lambda Wrapper 在 native 下的反射问题。
 */
@Mapper
public interface ModMetaMapper extends BaseMapper<ModMetaPO> {

    /**
     * 插入或更新解析结果（逻辑删除的记录会被恢复）。
     *
     * @param po 缓存行，createTime/updateTime 由 repository 显式传入
     * @return 受影响行数
     */
    @Insert("""
            INSERT INTO mod_meta
                (file_name, file_path, size_bytes, last_modified, vpk_version, file_count, primary_tag, secondary_tags,
                 title, author, version, description, parse_error, disabled, create_time, update_time, deleted)
            VALUES (#{fileName}, #{filePath}, #{sizeBytes}, #{lastModified}, #{vpkVersion}, #{fileCount}, #{primaryTag},
                    #{secondaryTags}, #{title}, #{author}, #{version}, #{description}, #{parseError}, #{disabled},
                    #{createTime}, #{updateTime}, 0)
            ON CONFLICT(file_name) DO UPDATE SET
                file_path = excluded.file_path,
                size_bytes = excluded.size_bytes,
                last_modified = excluded.last_modified,
                vpk_version = excluded.vpk_version,
                file_count = excluded.file_count,
                primary_tag = excluded.primary_tag,
                secondary_tags = excluded.secondary_tags,
                title = excluded.title,
                author = excluded.author,
                version = excluded.version,
                description = excluded.description,
                parse_error = excluded.parse_error,
                disabled = excluded.disabled,
                update_time = excluded.update_time,
                deleted = 0
            """)
    int upsert(ModMetaPO po);

    /**
     * 只刷新文件绝对路径（启停移动文件后调用，解析结果保持有效）。
     *
     * @param fileName 文件名（小写）
     * @param filePath 移动后的绝对路径
     * @param now      更新时间
     * @return 受影响行数
     */
    @Update("""
            UPDATE mod_meta SET file_path = #{filePath}, update_time = #{now}
            WHERE file_name = #{fileName} AND deleted = 0
            """)
    int updatePath(@Param("fileName") String fileName, @Param("filePath") String filePath,
                   @Param("now") LocalDateTime now);

    /**
     * 只刷新禁用状态与路径（启停后调用，不重写解析结果）。
     *
     * @param fileName 文件名（小写）
     * @param filePath 移动后的绝对路径
     * @param disabled 是否禁用
     * @param now      更新时间
     * @return 受影响行数
     */
    @Update("""
            UPDATE mod_meta SET file_path = #{filePath}, disabled = #{disabled}, update_time = #{now}
            WHERE file_name = #{fileName} AND deleted = 0
            """)
    int updatePathAndDisabled(@Param("fileName") String fileName, @Param("filePath") String filePath,
                              @Param("disabled") boolean disabled, @Param("now") LocalDateTime now);

    /**
     * 重命名缓存主键：文件被外部改名后，解析结果仍然有效，只换键。
     *
     * @param oldFileName 原文件名（小写）
     * @param newFileName 新文件名（小写）
     * @param updateTime  更新时间
     * @return 受影响行数
     */
    @Update("""
            UPDATE mod_meta SET file_name = #{newFileName}, update_time = #{updateTime}
            WHERE file_name = #{oldFileName}
            """)
    int renameFileName(@Param("oldFileName") String oldFileName,
                       @Param("newFileName") String newFileName,
                       @Param("updateTime") LocalDateTime updateTime);

    /**
     * 逻辑删除不在保留列表中的缓存行。
     *
     * @param keep  需要保留的文件名列表（不能为空，调用方需先判断）
     * @param now   更新时间
     * @return 受影响行数
     */
    @Update("""
            <script>
            UPDATE mod_meta SET deleted = 1, update_time = #{now}
            WHERE deleted = 0 AND file_name NOT IN
            <foreach collection="keep" item="name" open="(" separator="," close=")">#{name}</foreach>
            </script>
            """)
    int softDeleteExcept(@Param("keep") List<String> keep, @Param("now") LocalDateTime now);
}
