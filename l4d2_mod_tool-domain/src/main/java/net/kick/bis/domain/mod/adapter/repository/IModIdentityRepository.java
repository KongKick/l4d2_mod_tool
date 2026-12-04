package net.kick.bis.domain.mod.adapter.repository;

import net.kick.bis.domain.mod.model.valobj.ModIdentity;

import java.util.Collection;
import java.util.List;

/**
 * Mod 文件身份仓储端口（domain 层）。
 *
 * <p>只记录「文件系统身份 ↔ 当前文件名」的映射，用于在文件名被外部修改后认回同一个 VPK。
 * 解析结果缓存仍在 mod_meta，标签仍在 mod_tag，本仓储不承载业务数据。
 *
 * <p>实现位于 infrastructure，使用 SQLite 的 mod_identity 表。
 * 记录以绝对路径区分：同一身份键可能对应多个文件（大小/时间完全相同的分段包），
 * 根目录与 workshop 也可能同时存在同名 VPK。
 */
public interface IModIdentityRepository {

    /**
     * 读取全部身份记录。
     *
     * @return 全部记录；表为空时返回空列表
     * 副作用：只读 mod_identity 表
     */
    List<ModIdentity> findAll();

    /**
     * 写入一条身份记录（同一路径只保留最新快照）。
     *
     * @param identity 当前扫描到的文件身份
     * 副作用：删除同路径旧行后插入新行
     */
    void upsert(ModIdentity identity);

    /**
     * 删除不在保留列表中的身份记录。
     *
     * @param keepFilePaths 仍需保留的绝对路径列表；为空时不做任何事
     * 副作用：删除 mod_identity 表中的多余行
     */
    void deleteExcept(Collection<String> keepFilePaths);

    /**
     * 按绝对路径删除单条身份记录。
     *
     * <p>文件被移出 addons（移入回收站、移动到其他目录）时调用：
     * 文件名已不在磁盘上，保留旧记录会让「之后恢复成另一个名字」被误判为外部改名。
     *
     * @param filePath 文件原绝对路径
     * 副作用：删除 mod_identity 表中该路径的行（不存在时无操作）
     */
    void deleteByFilePath(String filePath);
}
