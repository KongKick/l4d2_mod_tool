package net.kick.bis.infrastructure.adapter.repository;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.mod.adapter.repository.IModMetaRepository;
import net.kick.bis.domain.mod.model.entity.ModEntity;
import net.kick.bis.domain.mod.model.valobj.ModMeta;
import net.kick.bis.domain.mod.model.valobj.ModMetaCache;
import net.kick.bis.infrastructure.dao.mapper.ModMetaMapper;
import net.kick.bis.infrastructure.dao.po.ModMetaPO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Mod 元数据缓存仓储的 SQLite 实现。
 *
 * <p>只缓存 VPK 解析结果与文件绝对路径；启停状态始终以磁盘扫描结果为准。
 * 返回的 {@link ModMetaCache} 只做数据搬运，是否可用由领域层按文件指纹判断。
 */
@Slf4j
@Component
public class ModMetaRepositoryImpl implements IModMetaRepository {

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };

    @Autowired
    private ModMetaMapper modMetaMapper;

    @Autowired
    private ObjectMapper objectMapper;

    @Override
    public List<ModMetaCache> findMeta(List<String> fileNames) {
        List<ModMetaCache> result = new ArrayList<>();
        if (fileNames == null || fileNames.isEmpty()) {
            return result;
        }
        for (String fileName : fileNames) {
            String key = key(fileName);
            ModMetaPO po = modMetaMapper.selectById(key);
            if (po == null) {
                continue;
            }
            result.add(new ModMetaCache(po.getFileName(), po.getFilePath(), toMeta(po),
                    Boolean.TRUE.equals(po.getDisabled())));
        }
        return result;
    }

    @Override
    public void upsertMeta(ModEntity entity) {
        ModMeta meta = entity.getMeta();
        if (meta == null) {
            throw new IllegalArgumentException("实体未挂载解析元数据：" + entity.getFileName());
        }
        LocalDateTime now = LocalDateTime.now();
        modMetaMapper.upsert(ModMetaPO.builder()
                .fileName(key(entity.getFileName()))
                .filePath(entity.getFilePath())
                .sizeBytes(meta.getParsedSizeBytes())
                .lastModified(meta.getParsedLastModified())
                .vpkVersion(meta.getVpkVersion())
                .fileCount(meta.getFileCount())
                .primaryTag(meta.getPrimaryTag())
                .secondaryTags(writeSecondary(meta.getSecondaryTags()))
                .title(meta.getTitle())
                .author(meta.getAuthor())
                .version(meta.getVersion())
                .description(meta.getDescription())
                .parseError(meta.getParseError())
                .disabled(!entity.isEnabled())
                .createTime(now)
                .updateTime(now)
                .build());
    }

    @Override
    public void updateMetaPath(String fileName, String filePath) {
        modMetaMapper.updatePath(key(fileName), filePath, LocalDateTime.now());
    }

    @Override
    public void updateMetaState(String fileName, String filePath, boolean disabled) {
        modMetaMapper.updatePathAndDisabled(key(fileName), filePath, disabled, LocalDateTime.now());
    }

    @Override
    public void deleteMeta(String fileName) {
        // 不用 deleteById：MP 的 deleteById(Serializable) 是接口 default 方法，native 下代理无法分发
        modMetaMapper.delete(new QueryWrapper<ModMetaPO>().eq("file_name", key(fileName)));
    }

    @Override
    public void renameMeta(String oldFileName, String newFileName) {
        String from = key(oldFileName);
        String to = key(newFileName);
        if (from == null || to == null || from.equals(to)) {
            return;
        }
        // 目标位置可能有旧记录（含软删行），先清掉再改名
        modMetaMapper.delete(new QueryWrapper<ModMetaPO>().eq("file_name", to));
        modMetaMapper.renameFileName(from, to, LocalDateTime.now());
    }

    @Override
    public void restoreMeta(ModMetaCache cache) {
        if (cache == null || cache.getMeta() == null) {
            return;
        }
        ModMeta meta = cache.getMeta();
        LocalDateTime now = LocalDateTime.now();
        modMetaMapper.upsert(ModMetaPO.builder()
                .fileName(key(cache.getCacheKey()))
                .filePath(cache.getFilePath())
                .sizeBytes(meta.getParsedSizeBytes())
                .lastModified(meta.getParsedLastModified())
                .vpkVersion(meta.getVpkVersion())
                .fileCount(meta.getFileCount())
                .primaryTag(meta.getPrimaryTag())
                .secondaryTags(writeSecondary(meta.getSecondaryTags()))
                .title(meta.getTitle())
                .author(meta.getAuthor())
                .version(meta.getVersion())
                .description(meta.getDescription())
                .parseError(meta.getParseError())
                .disabled(cache.isDisabled())
                .createTime(now)
                .updateTime(now)
                .build());
    }

    @Override
    public void deleteMetaExcept(List<String> keepFileNames) {
        if (keepFileNames == null || keepFileNames.isEmpty()) {
            // 全量为空时不清理：可能是 addons 目录暂时不可读，避免误删全部缓存
            return;
        }
        List<String> keys = new ArrayList<>(keepFileNames.size());
        for (String name : keepFileNames) {
            keys.add(key(name));
        }
        modMetaMapper.softDeleteExcept(keys, LocalDateTime.now());
    }

    /** PO → 领域值对象；数据库缺失的指纹按 0 处理，领域层比对时自然不会命中 */
    private ModMeta toMeta(ModMetaPO po) {
        return ModMeta.fromStored(
                po.getSizeBytes() == null ? 0L : po.getSizeBytes(),
                po.getLastModified() == null ? 0L : po.getLastModified(),
                po.getVpkVersion() == null ? 0 : po.getVpkVersion(),
                po.getFileCount() == null ? -1 : po.getFileCount(),
                po.getPrimaryTag(),
                parseSecondary(po.getSecondaryTags()),
                po.getTitle(),
                po.getAuthor(),
                po.getVersion(),
                po.getDescription(),
                po.getParseError());
    }

    private String key(String fileName) {
        return fileName == null ? null : fileName.toLowerCase(Locale.ROOT);
    }

    private List<String> parseSecondary(String json) {
        if (json == null || json.isBlank()) {
            return new ArrayList<>();
        }
        try {
            List<String> parsed = objectMapper.readValue(json, STRING_LIST);
            return parsed == null ? new ArrayList<>() : new ArrayList<>(parsed);
        } catch (Exception e) {
            log.warn("mod_meta.secondary_tags 解析失败，按空列表处理: {}", json, e);
            return new ArrayList<>();
        }
    }

    private String writeSecondary(List<String> tags) {
        try {
            return objectMapper.writeValueAsString(tags == null ? List.of() : tags);
        } catch (Exception e) {
            throw new IllegalStateException("Mod 标签序列化失败: " + e.getMessage(), e);
        }
    }
}
