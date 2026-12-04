package net.kick.bis.domain.tagIndexStore.adapter.repository;

import net.kick.bis.domain.tagIndexStore.model.valobj.TagEntry;

/**
 * Mod 标签索引的仓储端口（domain 层）。
 *
 * <p>实现位于 infrastructure，使用 SQLite 的 mod_tag 表；
 * domain 不感知 MyBatis-Plus 与表结构。
 */
public interface ITagIndexRepository {

    /**
     * 按文件名查询标签。
     *
     * @param fileName 文件名（实现内部统一按小写匹配）
     * @return 标签条目；不存在返回 null
     */
    TagEntry find(String fileName);

    /**
     * 新增或覆盖标签。
     *
     * @param fileName 文件名（实现内部统一按小写保存）
     * @param entry    标签条目
     */
    void upsert(String fileName, TagEntry entry);

    /**
     * 删除标签。
     *
     * @param fileName 文件名（实现内部统一按小写匹配）
     */
    void delete(String fileName);

    /**
     * 文件改名时同步迁移标签与隐藏状态。
     *
     * @param oldFileName 旧文件名（实现内部统一按小写匹配）
     * @param newFileName 新文件名（实现内部统一按小写保存）
     */
    void rename(String oldFileName, String newFileName);

    /**
     * @return 表内是否没有任何标签，用于一次性 JSON 迁移判断
     */
    boolean isEmpty();
}
