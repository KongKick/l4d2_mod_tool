package net.kick.bis.infrastructure.adapter.repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.tagIndexStore.adapter.repository.ITagIndexRepository;
import net.kick.bis.domain.tagIndexStore.model.valobj.TagEntry;
import net.kick.bis.infrastructure.dao.mapper.ModTagMapper;
import net.kick.bis.infrastructure.dao.mapper.ModTagSecondaryMapper;
import net.kick.bis.infrastructure.dao.po.ModTagPO;
import net.kick.bis.infrastructure.dao.po.ModTagSecondaryPO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Mod 标签仓储的 SQLite 实现。
 *
 * <p>一级标签存 mod_tag，二级标签按「一个标签一行」存 mod_tag_secondary；
 * 保存时先整体软删二级标签，再逐条 UPSERT 恢复，保证集合语义与逻辑删除兼容。
 * PO 与领域对象之间的转换集中在本类，不扩散到 domain。
 */
@Slf4j
@Component
public class TagIndexRepositoryImpl implements ITagIndexRepository {

    @Autowired
    private ModTagMapper modTagMapper;

    @Autowired
    private ModTagSecondaryMapper modTagSecondaryMapper;

    @Override
    public TagEntry find(String fileName) {
        String key = key(fileName);
        ModTagPO po = modTagMapper.selectById(key);
        List<String> secondaryTags = modTagSecondaryMapper.findTags(key);
        if (po == null && secondaryTags.isEmpty()) {
            return null;
        }
        TagEntry entry = new TagEntry();
        entry.setPrimaryTag(po == null || po.getPrimaryTag() == null ? "" : po.getPrimaryTag());
        entry.setSecondaryTags(new ArrayList<>(secondaryTags));
        entry.setHidden(po != null && po.isHidden());
        return entry;
    }

    @Override
    public void upsert(String fileName, TagEntry entry) {
        String key = key(fileName);
        LocalDateTime now = LocalDateTime.now();
        modTagMapper.upsert(ModTagPO.builder()
                .fileName(key)
                .primaryTag(entry.getPrimaryTag() == null ? "" : entry.getPrimaryTag())
                .hidden(entry.isHidden())
                .createTime(now)
                .updateTime(now)
                .build());

        // 子表按集合整体覆盖：先软删全部旧标签，再逐条 UPSERT（命中已删行时恢复，不新插）
        modTagSecondaryMapper.softDeleteByFileName(key, now);
        List<String> secondaryTags = entry.getSecondaryTags();
        if (secondaryTags == null) {
            return;
        }
        for (int i = 0; i < secondaryTags.size(); i++) {
            String tag = secondaryTags.get(i);
            if (tag == null || tag.isBlank()) {
                continue;
            }
            modTagSecondaryMapper.upsert(ModTagSecondaryPO.builder()
                    .fileName(key)
                    .tag(tag.trim())
                    .sortNo(i)
                    .createTime(now)
                    .updateTime(now)
                    .build());
        }
    }

    @Override
    public void delete(String fileName) {
        String key = key(fileName);
        // 不用 deleteById：MP 的 deleteById(Serializable) 是接口 default 方法，native 下代理无法分发
        modTagMapper.delete(new QueryWrapper<ModTagPO>().eq("file_name", key));
        // 删除主标签时同步软删子标签，避免孤儿行
        modTagSecondaryMapper.softDeleteByFileName(key, LocalDateTime.now());
    }

    @Override
    public boolean isEmpty() {
        return modTagMapper.selectCount(null) == 0;
    }

    @Override
    public void rename(String oldFileName, String newFileName) {
        String from = key(oldFileName);
        String to = key(newFileName);
        if (from.equals(to)) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        // 目标文件名可能残留旧的软删索引，先物理清理，避免迁移主键冲突
        modTagMapper.purgeByFileName(to);
        modTagSecondaryMapper.purgeByFileName(to);
        modTagMapper.renameFileName(from, to, now);
        modTagSecondaryMapper.renameFileName(from, to, now);
    }

    private String key(String fileName) {
        return fileName.toLowerCase(Locale.ROOT);
    }
}
