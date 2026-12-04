package net.kick.bis.infrastructure.dao.mapper;

import net.kick.bis.infrastructure.dao.po.ModIdentityPO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * Mod 文件身份表的 MyBatis-Plus Mapper。
 *
 * <p>表用自增主键、identity_key 不唯一：多个文件的大小/创建时间/修改时间可能完全相同
 * （如分段音频包），身份键不能承担唯一约束。记录按绝对路径区分——
 * 根目录与 workshop 可能同时存在同名 VPK，文件名也不唯一。
 */
@Mapper
public interface ModIdentityMapper {

    /**
     * 读取全部身份记录。
     *
     * @return 全部记录；表为空时返回空列表
     */
    @Select("""
            SELECT identity_key, file_key, file_name, file_path, size_bytes, last_modified, creation_time
            FROM mod_identity
            WHERE deleted = 0
            """)
    List<ModIdentityPO> selectAll();

    /**
     * 写入一条身份记录。
     *
     * @param po 身份行，createTime/updateTime 由 repository 显式传入
     * @return 受影响行数
     */
    @Insert("""
            INSERT INTO mod_identity
                (identity_key, file_key, file_name, file_path, size_bytes, last_modified, creation_time,
                 create_time, update_time, deleted)
            VALUES (#{identityKey}, #{fileKey}, #{fileName}, #{filePath}, #{sizeBytes}, #{lastModified},
                    #{creationTime}, #{createTime}, #{updateTime}, 0)
            """)
    int insert(ModIdentityPO po);

    /**
     * 物理删除指定路径下的旧记录（同一路径只保留一条最新快照）。
     *
     * <p>Windows 路径大小写不敏感，这里按 lower 比较，避免同一文件因大小写差异留下两行。
     *
     * @param filePath 文件绝对路径
     * @return 受影响行数
     */
    @Delete("DELETE FROM mod_identity WHERE lower(file_path) = lower(#{filePath})")
    int deleteByFilePath(@Param("filePath") String filePath);

    /**
     * 物理删除已不在磁盘上的身份记录。
     *
     * @param filePaths 仍需保留的绝对路径列表（不能为空）
     * @return 受影响行数
     */
    @Delete("""
            <script>
            DELETE FROM mod_identity WHERE file_path IS NULL OR lower(file_path) NOT IN
            <foreach collection="filePaths" item="path" open="(" separator="," close=")">lower(#{path})</foreach>
            </script>
            """)
    int deleteNotIn(@Param("filePaths") List<String> filePaths);
}
