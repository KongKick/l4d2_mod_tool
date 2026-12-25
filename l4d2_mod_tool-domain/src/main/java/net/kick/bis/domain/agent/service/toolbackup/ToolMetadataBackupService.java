package net.kick.bis.domain.agent.service.toolbackup;

/*
 * 文件职责：复杂工具（移动/重命名/回收站/快照恢复）的 SQLite 索引元数据写前快照与回滚补偿。
 * 所属领域：agent（AI 会话工具备份）。
 * 关键依赖：ITagIndexStore、IModMetaRepository、IModIdentityRepository、
 *          IRecycleItemRepository、ISnapshotIndexRepository、ObjectMapper。
 * 被谁调用：ToolFileBackupService（prepare 时 capture / complete 时 captureAfter / 回滚时 restore）。
 * 数据来源/去向：读取并回写 mod_tag、mod_meta、mod_identity、recycle_item、snapshot 表。
 *
 * 设计说明：
 *   1）文件恢复由 ToolFileBackupService 负责，本服务只补偿「文件回滚后数据库索引仍指向新状态」的问题；
 *   2）所有捕获内容转成自定义简单 JSON DTO 存储，不直接序列化不可变领域对象；
 *   3）captureAfter 通过「执行前后索引 ID 集合差异」识别工具动态新增的回收站条目 / 快照行；
 *   4）restore 逐项 try/catch，单个索引失败不影响其余补偿，错误明细返回给上层汇总。
 */

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import net.kick.bis.domain.mod.adapter.repository.IModIdentityRepository;
import net.kick.bis.domain.mod.adapter.repository.IModMetaRepository;
import net.kick.bis.domain.mod.model.valobj.ModIdentity;
import net.kick.bis.domain.mod.model.valobj.ModMeta;
import net.kick.bis.domain.mod.model.valobj.ModMetaCache;
import net.kick.bis.domain.recycle.adapter.repository.IRecycleItemRepository;
import net.kick.bis.domain.recycle.model.valobj.RecycleItemSummary;
import net.kick.bis.domain.snapshot.adapter.repository.ISnapshotIndexRepository;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotSummary;
import net.kick.bis.domain.tagIndexStore.model.valobj.TagEntry;
import net.kick.bis.domain.tagIndexStore.service.ITagIndexStore;
import net.kick.bis.types.enums.RecycleKindEnum;
import net.kick.bis.types.enums.SnapshotTypeEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 工具副作用的元数据（SQLite 索引）备份与恢复服务。
 */
@Component
public class ToolMetadataBackupService {

    @Autowired
    private ITagIndexStore tagIndexStore;

    @Autowired
    private IModMetaRepository modMetaRepository;

    @Autowired
    private IModIdentityRepository modIdentityRepository;

    @Autowired
    private IRecycleItemRepository recycleItemRepository;

    @Autowired
    private ISnapshotIndexRepository snapshotIndexRepository;

    @Autowired
    private ObjectMapper objectMapper;

    /**
     * 写前捕获：基于候选文件路径与工具入参，记录受影响 Mod 的标签/元数据、身份行、
     * 回收站条目行、快照索引行，以及当前全部回收站/快照 ID 集合（供 complete 计算新增项）。
     *
     * @param toolName       工具名
     * @param toolInput      工具入参 JSON
     * @param candidatePaths 写前候选文件路径（ToolFileEffectRegistry.resolve 的结果）
     * @return 元数据快照 JSON；无需关注元数据的工具返回 null
     */
    public String capture(String toolName, String toolInput, List<Path> candidatePaths) {
        MetadataSnapshot snapshot = new MetadataSnapshot();
        JsonNode args = parseArgs(toolInput);

        // 1）受影响 Mod 文件名（小写）：来自候选 VPK 路径 + 入参显式文件名
        Set<String> modNames = new LinkedHashSet<>();
        if (candidatePaths != null) {
            for (Path path : candidatePaths) {
                String name = path.getFileName() == null ? null : path.getFileName().toString();
                if (name != null && name.toLowerCase(Locale.ROOT).endsWith(".vpk")) {
                    modNames.add(name.toLowerCase(Locale.ROOT));
                }
            }
        }
        collectInputNames(args, modNames);
        for (String modName : modNames) {
            snapshot.tags.put(modName, readTag(modName));
            snapshot.metas.put(modName, readMeta(modName));
        }

        // 2）身份行：仅 VPK 文件有身份记录
        Map<String, ModIdentity> allIdentities = new LinkedHashMap<>();
        for (ModIdentity identity : modIdentityRepository.findAll()) {
            if (identity != null && identity.getFilePath() != null) {
                allIdentities.put(normalizePathKey(identity.getFilePath()), identity);
            }
        }
        if (candidatePaths != null) {
            for (Path path : candidatePaths) {
                String pathKey = normalizePathKey(path.toString());
                if (pathKey.endsWith(".vpk")) {
                    ModIdentity identity = allIdentities.get(pathKey);
                    snapshot.identities.put(pathKey, identity == null ? null : IdentityState.of(identity));
                }
            }
        }

        // 3）回收站索引：记录全量 ID 集合 + 入参涉及条目的写前行
        Map<String, RecycleItemSummary> allRecycle = new LinkedHashMap<>();
        for (RecycleItemSummary item : recycleItemRepository.findAll()) {
            if (item != null && item.getId() != null) {
                allRecycle.put(item.getId(), item);
            }
        }
        snapshot.knownRecycleIds.addAll(allRecycle.keySet());
        for (String id : readRecycleIds(args)) {
            RecycleItemSummary item = allRecycle.get(id);
            snapshot.recycleItems.put(id, item == null ? null : RecycleState.of(item));
        }

        // 4）快照索引：记录全量 ID 集合 + 可能被删除/覆盖的快照行
        Map<String, SnapshotSummary> allSnapshots = new LinkedHashMap<>();
        for (SnapshotSummary item : snapshotIndexRepository.findAll()) {
            if (item != null && item.getId() != null) {
                allSnapshots.put(item.getId(), item);
            }
        }
        snapshot.knownSnapshotIds.addAll(allSnapshots.keySet());
        String trashSnapshotId = textOrNull(args, "snapshotId");
        if (trashSnapshotId != null && !trashSnapshotId.isBlank()) {
            SnapshotSummary item = allSnapshots.get(trashSnapshotId);
            snapshot.snapshots.put(trashSnapshotId, item == null ? null : SnapshotState.of(item));
        }
        // restoreRecycleItems 里恢复快照类条目时，目标快照行可能从无到有或从有到无
        for (String id : readRecycleIds(args)) {
            RecycleItemSummary item = allRecycle.get(id);
            if (item != null && item.getKind() == RecycleKindEnum.SNAPSHOT && item.getOriginalName() != null) {
                String snapshotId = item.getOriginalName();
                if (!snapshotId.isBlank() && !snapshot.snapshots.containsKey(snapshotId)) {
                    SnapshotSummary row = allSnapshots.get(snapshotId);
                    snapshot.snapshots.put(snapshotId, row == null ? null : SnapshotState.of(row));
                }
            }
        }
        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (Exception e) {
            throw new IllegalStateException("序列化元数据写前快照失败：" + e.getMessage(), e);
        }
    }

    /**
     * 写后补充：通过「当前索引 ID 集合 - 写前 ID 集合」识别工具动态新增的回收站项、快照行，
     * 并记录目录差异扫描发现的新建文件路径。
     *
     * @param beforeJson   写前快照 JSON
     * @param createdPaths 工具执行后新出现的文件路径（写前不存在）
     * @return 补充后的完整元数据 JSON
     */
    public String captureAfter(String beforeJson, List<Path> createdPaths) {
        if (beforeJson == null || beforeJson.isBlank()) {
            return beforeJson;
        }
        MetadataSnapshot snapshot = readSnapshot(beforeJson);
        for (RecycleItemSummary item : recycleItemRepository.findAll()) {
            if (item == null || item.getId() == null) {
                continue;
            }
            if (!snapshot.knownRecycleIds.contains(item.getId()) && !snapshot.createdRecycleIds.contains(item.getId())) {
                snapshot.createdRecycleIds.add(item.getId());
            }
        }
        for (SnapshotSummary item : snapshotIndexRepository.findAll()) {
            if (item == null || item.getId() == null) {
                continue;
            }
            if (!snapshot.knownSnapshotIds.contains(item.getId()) && !snapshot.createdSnapshotIds.contains(item.getId())) {
                snapshot.createdSnapshotIds.add(item.getId());
            }
        }
        if (createdPaths != null) {
            for (Path path : createdPaths) {
                String pathKey = normalizePathKey(path.toString());
                if (!snapshot.createdFilePaths.contains(pathKey)) {
                    snapshot.createdFilePaths.add(pathKey);
                }
            }
        }
        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (Exception e) {
            throw new IllegalStateException("序列化元数据写后快照失败：" + e.getMessage(), e);
        }
    }

    /**
     * 回滚时按写前/写后快照补偿数据库索引。
     *
     * 顺序：先清理工具新建文件对应的索引，再恢复写前捕获的标签/元数据/身份/回收站/快照行。
     * 所有操作都幂等，重复回滚同一批轮次不会产生额外影响。
     */
    public MetadataRestoreOutcome restore(String beforeJson, String afterJson) {
        MetadataRestoreOutcome outcome = new MetadataRestoreOutcome();
        if (beforeJson == null || beforeJson.isBlank()) {
            return outcome;
        }
        MetadataSnapshot before = readSnapshot(beforeJson);
        MetadataSnapshot after = afterJson == null || afterJson.isBlank() ? new MetadataSnapshot() : readSnapshot(afterJson);

        // 0）清理动态新建文件留下的索引（改名生成的新文件名、快照恢复新建的文件等）
        for (String createdPath : after.createdFilePaths) {
            if (!createdPath.endsWith(".vpk")) {
                // 文件身份、标签、元数据只针对 VPK 维护，伴随文件/清单文件只需文件级删除
                continue;
            }
            if (before.identities.containsKey(createdPath)) {
                continue;
            }
            deleteIdentityByNormalizedPath(outcome, createdPath);
            String fileName = fileNameOfPath(createdPath);
            if (fileName != null) {
                String nameKey = fileName.toLowerCase(Locale.ROOT);
                if (!before.tags.containsKey(nameKey)) {
                    // 即使写前未捕获该文件名，也清理工具新建 VPK 产生的标签/元数据残留
                    run(outcome, "删除新建文件标签 " + nameKey, () -> tagIndexStore.delete(nameKey));
                }
                if (!before.metas.containsKey(nameKey)) {
                    run(outcome, "删除新建文件元数据 " + nameKey, () -> modMetaRepository.deleteMeta(nameKey));
                }
            }
        }

        // 1）标签（mod_tag）
        for (Map.Entry<String, TagState> entry : before.tags.entrySet()) {
            String name = entry.getKey();
            TagState state = entry.getValue();
            if (state != null && state.existed) {
                run(outcome, "恢复标签 " + name, () -> {
                    tagIndexStore.save(name, state.primaryTag, state.secondaryTags);
                    tagIndexStore.setHidden(name, state.hidden);
                });
            } else if (state == null || !state.existed) {
                // 写前没有该标签：恢复为无（若写后新增则删除；若一直无也安全）
                if (after.tags.containsKey(name)) {
                    run(outcome, "删除新增标签 " + name, () -> tagIndexStore.delete(name));
                }
            }
        }

        // 2）元数据缓存（mod_meta）
        for (Map.Entry<String, MetaState> entry : before.metas.entrySet()) {
            String name = entry.getKey();
            MetaState state = entry.getValue();
            if (state != null && state.existed) {
                run(outcome, "恢复元数据 " + name, () -> {
                    ModMeta meta = ModMeta.fromStored(
                            state.parsedSizeBytes, state.parsedLastModified, state.vpkVersion, state.fileCount,
                            state.primaryTag, state.secondaryTags == null ? new ArrayList<>() : state.secondaryTags,
                            state.title, state.author, state.version, state.description, state.parseError);
                    ModMetaCache cache = new ModMetaCache(name, state.filePath, meta, state.disabled);
                    modMetaRepository.restoreMeta(cache);
                });
            } else if (after.metas.containsKey(name)) {
                run(outcome, "删除新增元数据 " + name, () -> modMetaRepository.deleteMeta(name));
            }
        }

        // 3）文件身份（mod_identity）：先删再插，保证同路径恢复成写前记录
        for (Map.Entry<String, IdentityState> entry : before.identities.entrySet()) {
            String pathKey = entry.getKey();
            IdentityState state = entry.getValue();
            if (state != null) {
                run(outcome, "恢复文件身份 " + pathKey, () -> {
                    modIdentityRepository.deleteByFilePath(state.filePath);
                    modIdentityRepository.upsert(new ModIdentity(
                            state.fileKey, state.fileName, state.filePath,
                            state.sizeBytes, state.lastModified, state.creationTime));
                });
            } else {
                deleteIdentityByNormalizedPath(outcome, pathKey);
            }
        }

        // 4）回收站索引（recycle_item）
        for (Map.Entry<String, RecycleState> entry : before.recycleItems.entrySet()) {
            String id = entry.getKey();
            RecycleState state = entry.getValue();
            if (state != null) {
                run(outcome, "恢复回收站索引 " + id, () -> recycleItemRepository.upsert(state.toSummary(id)));
            } else {
                run(outcome, "删除新增回收站索引 " + id, () -> recycleItemRepository.delete(id));
            }
        }
        for (String createdId : after.createdRecycleIds) {
            if (before.recycleItems.containsKey(createdId)) {
                // 写前已捕获的条目由上面的写前状态决定，不重复删
                continue;
            }
            run(outcome, "删除工具新建回收站索引 " + createdId, () -> recycleItemRepository.delete(createdId));
        }

        // 5）快照索引（snapshot）
        for (Map.Entry<String, SnapshotState> entry : before.snapshots.entrySet()) {
            String id = entry.getKey();
            SnapshotState state = entry.getValue();
            if (state != null) {
                run(outcome, "恢复快照索引 " + id, () -> snapshotIndexRepository.upsert(state.toSummary(id)));
            } else {
                run(outcome, "删除新增快照索引 " + id, () -> snapshotIndexRepository.delete(id));
            }
        }
        for (String createdId : after.createdSnapshotIds) {
            if (before.snapshots.containsKey(createdId)) {
                continue;
            }
            run(outcome, "删除工具新建快照索引 " + createdId, () -> snapshotIndexRepository.delete(createdId));
        }
        return outcome;
    }

    // ==================== 写前读取 ====================

    private TagState readTag(String modName) {
        TagEntry entry = tagIndexStore.get(modName);
        if (entry == null) {
            return null;
        }
        TagState state = new TagState();
        state.existed = true;
        state.primaryTag = entry.getPrimaryTag();
        state.secondaryTags = entry.getSecondaryTags() == null
                ? new ArrayList<>() : new ArrayList<>(entry.getSecondaryTags());
        state.hidden = entry.isHidden();
        return state;
    }

    private MetaState readMeta(String modName) {
        List<ModMetaCache> list = modMetaRepository.findMeta(List.of(modName));
        if (list == null || list.isEmpty()) {
            return null;
        }
        ModMetaCache cache = list.get(0);
        if (cache == null || cache.getMeta() == null) {
            return null;
        }
        ModMeta meta = cache.getMeta();
        MetaState state = new MetaState();
        state.existed = true;
        state.cacheKey = cache.getCacheKey();
        state.filePath = cache.getFilePath();
        state.disabled = cache.isDisabled();
        state.parsedSizeBytes = meta.getParsedSizeBytes();
        state.parsedLastModified = meta.getParsedLastModified();
        state.vpkVersion = meta.getVpkVersion();
        state.fileCount = meta.getFileCount();
        state.primaryTag = meta.getPrimaryTag();
        state.secondaryTags = meta.getSecondaryTags() == null
                ? new ArrayList<>() : new ArrayList<>(meta.getSecondaryTags());
        state.title = meta.getTitle();
        state.author = meta.getAuthor();
        state.version = meta.getVersion();
        state.description = meta.getDescription();
        state.parseError = meta.getParseError();
        return state;
    }

    private static void collectInputNames(JsonNode args, Set<String> modNames) {
        for (String field : new String[]{"fileName", "newFileName"}) {
            JsonNode node = args.get(field);
            if (node != null && node.isTextual() && !node.asText().isBlank()) {
                addModName(modNames, node.asText().trim());
            }
        }
        JsonNode arr = args.get("fileNames");
        if (arr != null && arr.isArray()) {
            for (JsonNode item : arr) {
                if (item != null && item.isTextual() && !item.asText().isBlank()) {
                    addModName(modNames, item.asText().trim());
                }
            }
        }
    }

    private static void addModName(Set<String> modNames, String fileName) {
        modNames.add(fileName.toLowerCase(Locale.ROOT));
    }

    private static List<String> readRecycleIds(JsonNode args) {
        List<String> ids = new ArrayList<>();
        JsonNode arr = args.get("ids");
        if (arr != null && arr.isArray()) {
            for (JsonNode item : arr) {
                if (item != null && item.isTextual() && !item.asText().isBlank()) {
                    ids.add(item.asText().trim());
                }
            }
        }
        return ids;
    }

    private static String textOrNull(JsonNode args, String field) {
        JsonNode node = args.get(field);
        return node != null && node.isTextual() ? node.asText().trim() : null;
    }

    private JsonNode parseArgs(String toolInput) {
        try {
            String json = toolInput == null || toolInput.isBlank() ? "{}" : toolInput;
            JsonNode node = objectMapper.readTree(json);
            return node == null ? objectMapper.createObjectNode() : node;
        } catch (Exception e) {
            throw new IllegalArgumentException("解析工具入参失败：" + e.getMessage(), e);
        }
    }

    private MetadataSnapshot readSnapshot(String json) {
        try {
            MetadataSnapshot snapshot = objectMapper.readValue(json, MetadataSnapshot.class);
            return snapshot == null ? new MetadataSnapshot() : snapshot;
        } catch (Exception e) {
            throw new IllegalStateException("反序列化元数据快照失败：" + e.getMessage(), e);
        }
    }

    private static String normalizePathKey(String path) {
        return path.replace('\\', '/').toLowerCase(Locale.ROOT);
    }

    private static String fileNameOfPath(String pathKey) {
        int idx = pathKey.lastIndexOf('/');
        return idx < 0 ? pathKey : pathKey.substring(idx + 1);
    }

    /** 按规范化路径（小写/正斜杠）匹配并删除真实存储路径对应的身份行 */
    private void deleteIdentityByNormalizedPath(MetadataRestoreOutcome outcome, String normalizedPathKey) {
        boolean matched = false;
        for (ModIdentity identity : modIdentityRepository.findAll()) {
            if (identity != null && identity.getFilePath() != null
                    && normalizePathKey(identity.getFilePath()).equals(normalizedPathKey)) {
                matched = true;
                String actualPath = identity.getFilePath();
                run(outcome, "删除新增文件身份 " + actualPath, () -> modIdentityRepository.deleteByFilePath(actualPath));
            }
        }
        if (!matched) {
            // 索引中已不存在对应行，无需额外删除
            return;
        }
    }

    private static void run(MetadataRestoreOutcome outcome, String action, Runnable task) {
        try {
            task.run();
            outcome.restored++;
        } catch (Exception e) {
            outcome.failed++;
            outcome.errors.add(action + " 失败：" + e.getMessage());
        }
    }

    // ==================== JSON DTO ====================

    /** 一次复杂工具调用的元数据写前/写后快照 */
    @Data
    public static class MetadataSnapshot {
        /** Mod 文件名（小写） -> 标签行，null 表示写前不存在 */
        private Map<String, TagState> tags = new LinkedHashMap<>();
        /** Mod 文件名（小写） -> 元数据缓存行，null 表示写前不存在 */
        private Map<String, MetaState> metas = new LinkedHashMap<>();
        /** 规范化路径（小写、正斜杠）-> 身份行，null 表示写前不存在 */
        private Map<String, IdentityState> identities = new LinkedHashMap<>();
        /** 回收站条目 ID -> 索引行，null 表示写前不存在 */
        private Map<String, RecycleState> recycleItems = new LinkedHashMap<>();
        /** 快照 ID -> 索引行，null 表示写前不存在 */
        private Map<String, SnapshotState> snapshots = new LinkedHashMap<>();
        /** 写前已存在的全部回收站 ID（用于 complete 计算新增项） */
        private Set<String> knownRecycleIds = new LinkedHashSet<>();
        /** 写前已存在的全部快照 ID */
        private Set<String> knownSnapshotIds = new LinkedHashSet<>();
        /** 工具执行后新增的回收站条目 ID */
        private List<String> createdRecycleIds = new ArrayList<>();
        /** 工具执行后新增的快照 ID */
        private List<String> createdSnapshotIds = new ArrayList<>();
        /** 工具执行后新增的文件路径（目录差异扫描结果） */
        private List<String> createdFilePaths = new ArrayList<>();
    }

    @Data
    public static class TagState {
        private boolean existed;
        private String primaryTag;
        private List<String> secondaryTags = new ArrayList<>();
        private boolean hidden;
    }

    @Data
    public static class MetaState {
        private boolean existed;
        private String cacheKey;
        private String filePath;
        private boolean disabled;
        private long parsedSizeBytes;
        private long parsedLastModified;
        private int vpkVersion;
        private int fileCount;
        private String primaryTag;
        private List<String> secondaryTags = new ArrayList<>();
        private String title;
        private String author;
        private String version;
        private String description;
        private String parseError;
    }

    @Data
    public static class IdentityState {
        private String fileKey;
        private String fileName;
        private String filePath;
        private long sizeBytes;
        private long lastModified;
        private long creationTime;

        static IdentityState of(ModIdentity identity) {
            IdentityState state = new IdentityState();
            state.fileKey = identity.getFileKey();
            state.fileName = identity.getFileName();
            state.filePath = identity.getFilePath();
            state.sizeBytes = identity.getSizeBytes();
            state.lastModified = identity.getLastModified();
            state.creationTime = identity.getCreationTime();
            return state;
        }
    }

    @Data
    public static class RecycleState {
        private String kind;
        private String title;
        private String originalName;
        private String originalPath;
        private String originalLocation;
        private String originalRoot;
        private long sizeBytes;
        private int fileCount;
        private String payloadDir;
        private String deletedAt;
        private String createdAt;
        private String updatedAt;
        private boolean corrupt;
        private String error;

        static RecycleState of(RecycleItemSummary item) {
            RecycleState state = new RecycleState();
            state.kind = item.getKind() == null ? null : item.getKind().getValue();
            state.title = item.getTitle();
            state.originalName = item.getOriginalName();
            state.originalPath = item.getOriginalPath();
            state.originalLocation = item.getOriginalLocation();
            state.originalRoot = item.getOriginalRoot();
            state.sizeBytes = item.getSizeBytes();
            state.fileCount = item.getFileCount();
            state.payloadDir = item.getPayloadDir();
            state.deletedAt = item.getDeletedAt();
            state.createdAt = item.getCreatedAt();
            state.updatedAt = item.getUpdatedAt();
            state.corrupt = item.isCorrupt();
            state.error = item.getError();
            return state;
        }

        RecycleItemSummary toSummary(String id) {
            return RecycleItemSummary.builder()
                    .id(id)
                    .kind(kind == null ? null : RecycleKindEnum.fromValue(kind))
                    .title(title)
                    .originalName(originalName)
                    .originalPath(originalPath)
                    .originalLocation(originalLocation)
                    .originalRoot(originalRoot)
                    .sizeBytes(sizeBytes)
                    .fileCount(fileCount)
                    .payloadDir(payloadDir)
                    .deletedAt(deletedAt)
                    .createdAt(createdAt)
                    .updatedAt(updatedAt)
                    .corrupt(corrupt)
                    .error(error)
                    .build();
        }
    }

    @Data
    public static class SnapshotState {
        private String name;
        private String type;
        private String createdAt;
        private Long updatedAt;
        private String sourceRoot;
        private Integer itemCount;
        private Long totalBytes;
        private String directory;
        private Boolean hasAddonList;
        private Boolean corrupt;
        private String error;

        static SnapshotState of(SnapshotSummary item) {
            SnapshotState state = new SnapshotState();
            state.name = item.getName();
            state.type = item.getType() == null ? null : item.getType().getValue();
            state.createdAt = item.getCreatedAt();
            state.updatedAt = item.getUpdatedAt();
            state.sourceRoot = item.getSourceRoot();
            state.itemCount = item.getItemCount();
            state.totalBytes = item.getTotalBytes();
            state.directory = item.getDirectory();
            state.hasAddonList = item.getHasAddonList();
            state.corrupt = item.getCorrupt();
            state.error = item.getError();
            return state;
        }

        SnapshotSummary toSummary(String id) {
            SnapshotSummary summary = new SnapshotSummary();
            summary.setId(id);
            summary.setName(name);
            if (type != null) {
                try {
                    summary.setType(SnapshotTypeEnum.fromValue(type));
                } catch (Exception ignored) {
                    // 未知类型保留 null，不阻断索引恢复
                }
            }
            summary.setCreatedAt(createdAt);
            summary.setUpdatedAt(updatedAt);
            summary.setSourceRoot(sourceRoot);
            summary.setItemCount(itemCount);
            summary.setTotalBytes(totalBytes);
            summary.setDirectory(directory);
            summary.setHasAddonList(hasAddonList);
            summary.setCorrupt(corrupt);
            summary.setError(error);
            return summary;
        }
    }

    /** 元数据恢复结果汇总 */
    public static class MetadataRestoreOutcome {
        private int restored;
        private int failed;
        private final List<String> errors = new ArrayList<>();

        public int getRestored() {
            return restored;
        }

        public int getFailed() {
            return failed;
        }

        public List<String> getErrors() {
            return errors;
        }
    }
}