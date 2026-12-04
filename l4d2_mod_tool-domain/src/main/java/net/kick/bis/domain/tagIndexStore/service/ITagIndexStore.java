package net.kick.bis.domain.tagIndexStore.service;

import net.kick.bis.domain.tagIndexStore.model.valobj.TagEntry;

import java.util.List;

public interface ITagIndexStore {
    /**
     * 写入/清除单个文件的标签。
     *
     * @param fileName      文件名（大小写不敏感，内部统一转小写作为键）
     * @param primaryTag    主标签，null 视为空串
     * @param secondaryTags 副标签，null 元素与空白项会被过滤
     * @throws IllegalStateException 数据库写入失败
     * 副作用：写入或删除 mod_tag 表中的一行
     */
    void save(String fileName, String primaryTag, List<String> secondaryTags);

    /**
     * 查询文件标签。
     *
     * @param fileName 文件名（大小写不敏感）
     * @return 对应条目，未索引时返回 null
     * 副作用：只读 mod_tag 表
     */
    TagEntry get(String fileName);

    /**
     * 设置隐藏状态：只写本地索引，不改文件名，不影响游戏加载。
     *
     * @param fileName 文件名（大小写不敏感）
     * @param hidden   true 隐藏 / false 取消隐藏
     * 副作用：写入、恢复或删除 mod_tag 表中的一行
     */
    void setHidden(String fileName, boolean hidden);

    /**
     * 文件改名时同步迁移标签与隐藏状态。
     *
     * @param oldFileName 旧文件名（大小写不敏感）
     * @param newFileName 新文件名（大小写不敏感）
     * 副作用：更新 mod_tag 与 mod_tag_secondary 的 file_name
     */
    void rename(String oldFileName, String newFileName);

    /**
     * 删除文件的标签与隐藏状态（文件被删除时调用）。
     *
     * @param fileName 文件名（大小写不敏感）
     * 副作用：逻辑删除 mod_tag 与 mod_tag_secondary 中该文件的全部行
     */
    void delete(String fileName);
}
