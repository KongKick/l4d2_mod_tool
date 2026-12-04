package net.kick.bis.domain.tagIndexStore.service;

/*
 * 文件职责：Mod 自定义标签的领域服务，读写 SQLite 的 mod_tag 表（通过 ITagIndexRepository）。
 * 所属层：领域服务层（domain.tagIndexStore）。
 * 关键依赖：ITagIndexRepository（infrastructure 实现，SQLite + MyBatis-Plus）。
 * 数据流：Controller -> get/save -> Repository -> mod_tag 表；文件名统一转小写作为键。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.tagIndexStore.model.valobj.TagEntry;
import net.kick.bis.domain.tagIndexStore.adapter.repository.ITagIndexRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Mod 标签索引：标签与隐藏状态都按文件名记录，不写入文件名本身。
 *
 * <p>显示时用索引覆盖 VPK 自动识别结果；清除索引即恢复自动识别。
 * 隐藏只影响列表展示，不移动文件，也不影响游戏加载。
 * Mod 在 addons / disabled 之间移动时文件名不变，标签自然跟随。
 *
 * <p>生命周期：Spring 单例（@Service），无内存缓存，每次读写直接访问 SQLite。
 * 线程安全：单次读写由 SQLite 连接（单连接池）串行化；返回的 TagEntry 为新建对象，调用方修改不会影响库。
 */
@Slf4j
@Service
public class TagIndexStore implements ITagIndexStore {

    @Autowired
    private ITagIndexRepository tagIndexRepository;

    /**
     * 写入/清除单个文件的标签。
     *
     * @param fileName      文件名（大小写不敏感，内部统一转小写作为键）
     * @param primaryTag    主标签，null 视为空串
     * @param secondaryTags 副标签，null 元素与空白项会被过滤
     * @throws IllegalStateException 数据库写入失败
     * 副作用：写入或删除 mod_tag 表中的一行
     */
    @Override
    public void save(String fileName, String primaryTag, List<String> secondaryTags) {
        String key = key(fileName);
        String primary = primaryTag == null ? "" : primaryTag.trim();
        List<String> secondary = new ArrayList<>();
        if (secondaryTags != null) {
            for (String tag : secondaryTags) {
                String cleaned = tag == null ? "" : tag.trim();
                if (!cleaned.isEmpty()) {
                    secondary.add(cleaned);
                }
            }
        }
        // 保存标签时保留隐藏标记，避免编辑标签把隐藏状态清掉
        TagEntry existing = tagIndexRepository.find(key);
        boolean hidden = existing != null && existing.isHidden();
        if (primary.isEmpty() && secondary.isEmpty() && !hidden) {
            tagIndexRepository.delete(key);
            return;
        }
        TagEntry entry = new TagEntry();
        entry.setPrimaryTag(primary);
        entry.setSecondaryTags(secondary);
        entry.setHidden(hidden);
        tagIndexRepository.upsert(key, entry);
    }

    /**
     * 查询文件标签。
     *
     * @param fileName 文件名（大小写不敏感）
     * @return 对应条目，未索引时返回 null
     * 副作用：只读 mod_tag 表
     */
    @Override
    public TagEntry get(String fileName) {
        return tagIndexRepository.find(key(fileName));
    }

    @Override
    public void setHidden(String fileName, boolean hidden) {
        String key = key(fileName);
        TagEntry existing = tagIndexRepository.find(key);
        TagEntry entry = existing == null ? new TagEntry() : existing;
        entry.setHidden(hidden);
        // 取消隐藏时若没有任何标签，索引行已无意义，直接删除
        boolean emptyTags = (entry.getPrimaryTag() == null || entry.getPrimaryTag().isBlank())
                && (entry.getSecondaryTags() == null || entry.getSecondaryTags().isEmpty());
        if (!hidden && emptyTags) {
            tagIndexRepository.delete(key);
            return;
        }
        tagIndexRepository.upsert(key, entry);
    }

    @Override
    public void rename(String oldFileName, String newFileName) {
        tagIndexRepository.rename(oldFileName, newFileName);
    }

    @Override
    public void delete(String fileName) {
        tagIndexRepository.delete(key(fileName));
    }

    private String key(String fileName) {
        return fileName.toLowerCase(Locale.ROOT);
    }
}
