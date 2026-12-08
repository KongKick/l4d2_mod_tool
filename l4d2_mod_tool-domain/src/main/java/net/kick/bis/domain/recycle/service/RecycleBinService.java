package net.kick.bis.domain.recycle.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.mod.adapter.repository.IModMetaRepository;
import net.kick.bis.domain.mod.model.valobj.ModIdentity;
import net.kick.bis.domain.mod.model.valobj.ModLoadOrderEntry;
import net.kick.bis.domain.mod.service.IModLoadOrderService;
import net.kick.bis.domain.recycle.adapter.repository.IRecycleItemRepository;
import net.kick.bis.domain.recycle.model.valobj.RecycleItemDetail;
import net.kick.bis.domain.recycle.model.valobj.RecycleItemSummary;
import net.kick.bis.domain.recycle.model.valobj.RecycleManifest;
import net.kick.bis.domain.recycle.model.valobj.RecycleRestorePlan;
import net.kick.bis.domain.recycle.model.valobj.RecycleRestoreResult;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotSummary;
import net.kick.bis.domain.snapshot.service.ISnapshotService;
import net.kick.bis.domain.tagIndexStore.model.valobj.TagEntry;
import net.kick.bis.domain.tagIndexStore.service.ITagIndexStore;
import net.kick.bis.domain.vpk.service.support.VpkParser;
import net.kick.bis.types.common.DataDirs;
import net.kick.bis.types.common.FileTypeConstants;
import net.kick.bis.types.enums.ModLocationEnum;
import net.kick.bis.types.enums.RecycleConflictStrategyEnum;
import net.kick.bis.types.enums.RecycleKindEnum;
import net.kick.bis.types.enums.RecycleSortEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * 回收站实现：两阶段删除。
 *
 * <p>所有条目统一放在数据目录的 recycle/ 下，一个条目一个目录 + manifest.json；
 * SQLite 的 recycle_item 只做列表索引，索引缺失时按目录重建。
 * 文件移动优先 ATOMIC_MOVE，跨卷失败时退化为「复制 + 删除」。
 *
 * <p>Mod 删除后仍会清理 mod_tag / mod_meta / addonlist，这些信息已先写入 manifest，
 * 恢复时按 manifest 原样写回，包括标签、隐藏状态与 addonlist 的位置和启用值。
 *
 * <p>生命周期：Spring 单例（@Service）。
 * 线程安全：无内存状态；并发恢复同一条目由索引行删除的顺序兜底，不保证严格互斥。
 * 可变状态：无。
 */
@Slf4j
@Service
public class RecycleBinService implements IRecycleBinService {

    /** 清单文件名 */
    private static final String MANIFEST_FILE = "manifest.json";

    /** 清单结构版本 */
    private static final int MANIFEST_VERSION = 1;

    /** Mod 同名伴随文件扩展名（与 ModManageService 保持一致） */
    private static final String[] SIDECAR_EXTENSIONS = {
            FileTypeConstants.jpg(),
            FileTypeConstants.jpeg(),
            FileTypeConstants.png(),
            FileTypeConstants.gif(),
            FileTypeConstants.meta()
    };

    /** 条目 ID 时间戳格式 */
    private static final DateTimeFormatter ID_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private IRecycleItemRepository recycleItemRepository;

    @Autowired
    private ITagIndexStore tagIndexStore;

    @Autowired
    private IModLoadOrderService modLoadOrderService;

    @Autowired
    private IModMetaRepository modMetaRepository;

    @Autowired
    private net.kick.bis.domain.mod.adapter.repository.IModIdentityRepository modIdentityRepository;

    @Autowired
    private ISnapshotService snapshotService;

    @Override
    public Path recycleRoot() {
        return DataDirs.recycle();
    }

    @Override
    public List<RecycleItemSummary> list(RecycleKindEnum kind) {
        return list(kind, RecycleSortEnum.CREATED_AT, false);
    }

    /**
     * 列出回收站条目，并按指定字段与方向排序。
     *
     * <p>排序在服务层完成：条目列表是「索引 + 磁盘校准 + 名称回填」后的结果，
     * 创建/更新时间来自索引行，文件名是原始文件名，名称是回填后的展示名。
     *
     * @param kind      类型过滤；null 表示全部
     * @param sort      排序字段：文件名 / 名称 / 创建时间 / 更新时间；null 按创建时间
     * @param ascending true 正序 / false 倒序；时间缺失的记录固定排最后
     * @return 排序后的条目摘要；目录缺失的条目标记 corrupt
     * 副作用：只读索引，必要时按目录重建
     */
    @Override
    public List<RecycleItemSummary> list(RecycleKindEnum kind, RecycleSortEnum sort, boolean ascending) {
        List<RecycleItemSummary> indexed = new ArrayList<>(recycleItemRepository.findAll());
        // 索引为空但磁盘有条目（手工删库/迁移）：按目录重建，保证回收站仍可用
        if (indexed.isEmpty()) {
            indexed = rebuildIndexFromDisk();
        }
        // 索引与磁盘比对：条目目录被外部删除时标记损坏，便于界面提示只能彻底删除
        List<RecycleItemSummary> result = new ArrayList<>(indexed.size());
        for (RecycleItemSummary summary : indexed) {
            if (kind != null && summary.getKind() != kind) {
                continue;
            }
            if (summary.getPayloadDir() == null || !Files.isDirectory(Paths.get(summary.getPayloadDir()))) {
                summary.setCorrupt(true);
                summary.setError("回收站目录已被删除");
            }
            // 旧条目入站时 title 存的是文件名，这里按条目内的 VPK 补一次 Mod 名称，与 Mod 库展示保持一致
            if (summary.getKind() == RecycleKindEnum.MOD && !summary.isCorrupt()) {
                backfillModTitle(summary);
            }
            result.add(summary);
        }
        sortItems(result, sort, ascending);
        return result;
    }

    /**
     * 按请求的列表顺序排序。
     *
     * @param items     待排序列表（原地排序）
     * @param sort      排序字段；null 按创建时间
     * @param ascending true 正序 / false 倒序
     */
    private void sortItems(List<RecycleItemSummary> items, RecycleSortEnum sort, boolean ascending) {
        RecycleSortEnum field = sort == null ? RecycleSortEnum.CREATED_AT : sort;
        int dir = ascending ? 1 : -1;
        Comparator<RecycleItemSummary> byName = (a, b) ->
                dir * compareNullable(a.getOriginalName(), b.getOriginalName());
        if (field == RecycleSortEnum.FILE_NAME) {
            items.sort(byName);
            return;
        }
        if (field == RecycleSortEnum.TITLE) {
            items.sort((a, b) -> {
                int cmp = dir * compareNullable(displayName(a), displayName(b));
                return cmp != 0 ? cmp : byName.compare(a, b);
            });
            return;
        }
        if (field == RecycleSortEnum.UPDATED_AT) {
            items.sort((a, b) -> compareTime(a.getUpdatedAt(), b.getUpdatedAt(), dir, byName, a, b));
            return;
        }
        items.sort((a, b) -> compareTime(a.getCreatedAt(), b.getCreatedAt(), dir, byName, a, b));
    }

    /** 展示名：名称优先，缺失时退回原始文件名 */
    private String displayName(RecycleItemSummary summary) {
        return summary.getTitle() == null || summary.getTitle().isBlank()
                ? summary.getOriginalName()
                : summary.getTitle();
    }

    /** 两个 ISO-8601 时间比较：缺失的固定排最后 */
    private int compareTime(String a, String b, int dir,
                            Comparator<RecycleItemSummary> fallback,
                            RecycleItemSummary left, RecycleItemSummary right) {
        if (a == null && b == null) {
            return fallback.compare(left, right);
        }
        if (a == null) {
            return 1;
        }
        if (b == null) {
            return -1;
        }
        int cmp = dir * a.compareTo(b);
        return cmp != 0 ? cmp : fallback.compare(left, right);
    }

    /** 两个可空字符串比较：null 视为最小，忽略大小写 */
    private static int compareNullable(String a, String b) {
        if (a == null && b == null) {
            return 0;
        }
        if (a == null) {
            return -1;
        }
        if (b == null) {
            return 1;
        }
        return a.compareToIgnoreCase(b);
    }

    @Override
    public RecycleItemDetail detail(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("条目 ID 为空");
        }
        RecycleItemSummary summary = recycleItemRepository.findById(id);
        // 索引只是加速层：索引缺失时按目录名兜底，与恢复流程保持一致
        Path entryDir = summary == null || summary.getPayloadDir() == null
                ? recycleRoot().resolve(id)
                : Paths.get(summary.getPayloadDir());
        RecycleManifest manifest = readManifest(entryDir);
        if (summary == null && manifest == null) {
            throw new IllegalArgumentException("条目不存在或清单损坏：" + id);
        }
        boolean corrupt = !Files.isDirectory(entryDir);
        return RecycleItemDetail.builder()
                .id(id)
                .kind(manifest != null ? manifest.kindEnum() : summary.getKind())
                .title(manifest != null ? manifest.getTitle() : summary.getTitle())
                .originalName(manifest != null ? manifest.getOriginalName() : summary.getOriginalName())
                .originalPath(manifest != null ? manifest.getOriginalPath() : summary.getOriginalPath())
                .originalLocation(manifest != null ? manifest.getOriginalLocation() : summary.getOriginalLocation())
                .originalRoot(manifest != null ? manifest.getOriginalRoot() : summary.getOriginalRoot())
                .sizeBytes(manifest != null ? manifest.getSizeBytes() : summary.getSizeBytes())
                .fileCount(manifest != null ? manifest.getFileCount() : summary.getFileCount())
                .payloadDir(entryDir.toAbsolutePath().toString())
                .deletedAt(manifest != null ? manifest.getDeletedAt() : summary.getDeletedAt())
                .corrupt(corrupt)
                .error(corrupt ? "回收站目录已被删除" : null)
                .manifest(manifest)
                .build();
    }

    /** 扫描回收站目录，按 manifest 重建索引；索引只是加速层，磁盘始终可用 */
    private List<RecycleItemSummary> rebuildIndexFromDisk() {
        List<RecycleItemSummary> result = new ArrayList<>();
        Path root = recycleRoot();
        if (!Files.isDirectory(root)) {
            return result;
        }
        try (Stream<Path> stream = Files.list(root)) {
            for (Path dir : stream.filter(Files::isDirectory).toList()) {
                RecycleManifest manifest = readManifest(dir);
                if (manifest == null || manifest.getId() == null) {
                    continue;
                }
                saveIndex(dir, manifest);
                result.add(RecycleItemSummary.builder()
                        .id(manifest.getId())
                        .kind(manifest.kindEnum())
                        .title(manifest.getTitle())
                        .originalName(manifest.getOriginalName())
                        .originalPath(manifest.getOriginalPath())
                        .originalLocation(manifest.getOriginalLocation())
                        .originalRoot(manifest.getOriginalRoot())
                        .sizeBytes(manifest.getSizeBytes())
                        .fileCount(manifest.getFileCount())
                        .payloadDir(dir.toAbsolutePath().toString())
                        .deletedAt(manifest.getDeletedAt())
                        // 按目录重建时没有原始索引行：用移入回收站时间充当创建/更新时间
                        .createdAt(manifest.getDeletedAt())
                        .updatedAt(manifest.getDeletedAt())
                        .build());
            }
        } catch (IOException e) {
            log.warn("扫描回收站目录失败", e);
        }
        return result;
    }

    /**
     * 补全旧条目的 Mod 展示名称。
     *
     * <p>早期入站只把文件名写进 title，列表里无法像 Mod 库那样「名称在上、文件名在下」。
     * 这里按条目目录内的 VPK 解析 addoninfo 标题，成功后回写 manifest 与索引，避免每次列表重复解析。
     *
     * @param summary 回收站条目摘要
     * 副作用：只读解析 VPK；解析出非空标题时改写 manifest.json 与 SQLite 索引。
     */
    private void backfillModTitle(RecycleItemSummary summary) {
        String originalName = summary.getOriginalName();
        if (originalName == null || originalName.isBlank()) {
            return;
        }
        String current = summary.getTitle();
        if (current != null && !current.isBlank() && !current.equalsIgnoreCase(originalName)) {
            return;
        }
        Path entryDir = summary.getPayloadDir() == null
                ? recycleRoot().resolve(summary.getId())
                : Paths.get(summary.getPayloadDir());
        RecycleManifest manifest = readManifest(entryDir);
        if (manifest == null) {
            return;
        }
        Path vpk = entryDir.resolve(originalName);
        if (!Files.isRegularFile(vpk)) {
            return;
        }
        String title = resolveModTitle(vpk, originalName);
        if (title.equalsIgnoreCase(originalName)) {
            // 没有 addoninfo 标题，保持文件名为展示名称
            return;
        }
        summary.setTitle(title);
        manifest.setTitle(title);
        try {
            writeManifest(entryDir, manifest);
        } catch (IOException e) {
            log.warn("回写回收站 Mod 名称失败: {}", entryDir, e);
        }
        saveIndex(entryDir, manifest);
    }

    @Override
    public void trashMod(String addonDir, String fileName, String filePath) throws IOException {
        Path root = Paths.get(addonDir);
        if (!Files.isDirectory(root)) {
            throw new IllegalArgumentException("addons 目录无效：" + addonDir);
        }
        if (fileName == null || fileName.contains("\\") || fileName.contains("/")
                || !fileName.toLowerCase(Locale.ROOT).endsWith(FileTypeConstants.vpk())) {
            throw new IllegalArgumentException("非法文件名：" + fileName);
        }
        Path source = resolveModSource(root, fileName, filePath);
        ModLocationEnum location = locationOf(root, source);
        long size = Files.size(source);
        // 移动前解析展示名称：文件离开 addons 后只能从回收站目录里再读
        String title = resolveModTitle(source, fileName);

        // 先收集恢复所需的在线状态，再移动文件；任一步失败都不留下半条记录
        String base = baseName(fileName);
        List<RecycleManifest.PayloadFile> payloadFiles = new ArrayList<>();
        List<Path> sidecars = new ArrayList<>();
        for (String ext : SIDECAR_EXTENSIONS) {
            Path sidecar = source.resolveSibling(base + ext);
            if (Files.isRegularFile(sidecar)) {
                sidecars.add(sidecar);
            }
        }

        String id = newId();
        Path entryDir = recycleRoot().resolve(id);
        Files.createDirectories(entryDir);

        try {
            moveFile(source, entryDir.resolve(fileName));
            payloadFiles.add(RecycleManifest.PayloadFile.builder()
                    .name(fileName).size(size).sidecar(false).build());
            for (Path sidecar : sidecars) {
                String name = sidecar.getFileName().toString();
                long sidecarSize = Files.size(sidecar);
                try {
                    moveFile(sidecar, entryDir.resolve(name));
                    payloadFiles.add(RecycleManifest.PayloadFile.builder()
                            .name(name).size(sidecarSize).sidecar(true).build());
                } catch (IOException e) {
                    log.warn("伴随文件移入回收站失败: {}", sidecar, e);
                }
            }
        } catch (IOException e) {
            // 主文件移动失败：清理空目录并抛出，不写索引
            deleteDirectoryQuietly(entryDir);
            throw e;
        }

        // 先记录标签与 addonlist，再清理在线状态；这些清理失败不影响文件已安全入站
        TagEntry tag = null;
        try {
            tag = tagIndexStore.get(fileName);
        } catch (Exception e) {
            log.warn("读取标签失败: {}", fileName, e);
        }
        ModLoadOrderEntry orderEntry = null;
        try {
            ModLoadOrderEntry found = modLoadOrderService.findEntry(addonDir, fileName);
            if (found != null) {
                orderEntry = new ModLoadOrderEntry(found.getName(), found.getValue(), found.getIndex());
            }
        } catch (Exception e) {
            log.warn("读取 addonlist 条目失败: {}", fileName, e);
        }

        RecycleManifest manifest = RecycleManifest.builder()
                .schemaVersion(MANIFEST_VERSION)
                .id(id)
                .kind(RecycleKindEnum.MOD.getValue())
                .title(title)
                .deletedAt(LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME))
                .originalName(fileName)
                .originalPath(source.toAbsolutePath().toString())
                .originalLocation(location.getValue())
                .originalRoot(root.toAbsolutePath().toString())
                .sizeBytes(size)
                .fileCount(payloadFiles.size())
                .files(payloadFiles)
                .mod(RecycleManifest.ModPayload.builder()
                        .primaryTag(tag == null ? "" : tag.getPrimaryTag())
                        .secondaryTags(tag == null ? new ArrayList<>() : new ArrayList<>(tag.getSecondaryTags()))
                        .hidden(tag != null && tag.isHidden())
                        .loadOrder(orderEntry == null ? null : RecycleManifest.LoadOrderEntry.builder()
                                .name(orderEntry.getName())
                                .value(orderEntry.getValue())
                                .index(orderEntry.getIndex())
                                .build())
                        .build())
                .build();
        writeManifest(entryDir, manifest);

        cleanupModIndexes(addonDir, fileName, source.toAbsolutePath().toString());
        saveIndex(entryDir, manifest);
        log.info("Mod 已移入回收站: {} -> {}", source, entryDir);
    }

    @Override
    public void trashSnapshot(String snapshotId) throws IOException {
        SnapshotSummary summary = snapshotService.summaryOf(snapshotId);
        Path sourceDir = Paths.get(summary.getDirectory());
        String id = newId();
        Path entryDir = recycleRoot().resolve(id);
        Files.createDirectories(entryDir);
        Path target = entryDir.resolve(snapshotId);
        try {
            snapshotService.detach(snapshotId, target);
        } catch (Exception e) {
            deleteDirectoryQuietly(entryDir);
            throw e;
        }

        RecycleManifest manifest = RecycleManifest.builder()
                .schemaVersion(MANIFEST_VERSION)
                .id(id)
                .kind(RecycleKindEnum.SNAPSHOT.getValue())
                .title(summary.getName())
                .deletedAt(LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME))
                .originalName(snapshotId)
                .originalPath(sourceDir.toAbsolutePath().toString())
                .originalLocation(null)
                .originalRoot(null)
                .sizeBytes(summary.getTotalBytes() == null ? 0L : summary.getTotalBytes())
                .fileCount(summary.getItemCount() == null ? 0 : summary.getItemCount())
                .files(List.of())
                .snapshot(RecycleManifest.SnapshotPayload.builder()
                        .snapshotId(snapshotId)
                        .name(summary.getName())
                        .type(summary.getType() == null ? null : summary.getType().getValue())
                        .createdAt(summary.getCreatedAt())
                        .itemCount(summary.getItemCount() == null ? 0 : summary.getItemCount())
                        .hasAddonList(Boolean.TRUE.equals(summary.getHasAddonList()))
                        .build())
                .build();
        writeManifest(entryDir, manifest);
        saveIndex(entryDir, manifest);
        log.info("快照已移入回收站: {}", snapshotId);
    }

    @Override
    public RecycleRestorePlan plan(List<String> ids, String targetRoot) throws IOException {
        List<RecycleRestorePlan.PlanItem> items = new ArrayList<>();
        int restorable = 0;
        int conflict = 0;
        int blocked = 0;
        for (String id : safeIds(ids)) {
            RecycleManifest manifest = readManifestById(id);
            if (manifest == null) {
                items.add(RecycleRestorePlan.PlanItem.builder()
                        .id(id).title(id).restorable(false).detail("条目不存在或清单损坏").build());
                blocked++;
                continue;
            }
            RecycleKindEnum kind = manifest.kindEnum();
            if (kind == RecycleKindEnum.SNAPSHOT) {
                String snapshotId = manifest.getSnapshot().getSnapshotId();
                Path target = snapshotService.snapshotRoot().resolve(snapshotId);
                boolean exists = Files.exists(target);
                items.add(RecycleRestorePlan.PlanItem.builder()
                        .id(id).kind(kind).title(manifest.getTitle())
                        .targetPath(target.toString())
                        .conflict(exists)
                        .restorable(true)
                        .detail(exists ? "快照根目录已存在同名快照" : null)
                        .build());
                if (exists) {
                    conflict++;
                } else {
                    restorable++;
                }
                continue;
            }
            // Mod
            Path addonsRoot = resolveAddonsRoot(manifest, targetRoot);
            if (addonsRoot == null) {
                items.add(RecycleRestorePlan.PlanItem.builder()
                        .id(id).kind(kind).title(manifest.getTitle())
                        .restorable(false).detail("原 addons 目录已失效，请指定恢复目录").build());
                blocked++;
                continue;
            }
            Path target = targetForMod(manifest, addonsRoot);
            boolean exists = Files.exists(target);
            items.add(RecycleRestorePlan.PlanItem.builder()
                    .id(id).kind(kind).title(manifest.getTitle())
                    .targetPath(target.toString())
                    .conflict(exists)
                    .restorable(true)
                    .detail(exists ? "目标位置已存在同名文件" : null)
                    .build());
            if (exists) {
                conflict++;
            } else {
                restorable++;
            }
        }
        return RecycleRestorePlan.builder()
                .items(items)
                .targetRoot(targetRoot)
                .hasConflict(conflict > 0)
                .restorableCount(restorable)
                .conflictCount(conflict)
                .blockedCount(blocked)
                .build();
    }

    @Override
    public RecycleRestoreResult restore(List<String> ids, String targetRoot,
                                        RecycleConflictStrategyEnum strategy) throws IOException {
        RecycleConflictStrategyEnum safeStrategy =
                strategy == null ? RecycleConflictStrategyEnum.SKIP : strategy;
        int restored = 0;
        int skipped = 0;
        int failed = 0;
        List<String> messages = new ArrayList<>();

        for (String id : safeIds(ids)) {
            RecycleManifest manifest = readManifestById(id);
            if (manifest == null) {
                failed++;
                messages.add(id + "：条目不存在或清单损坏");
                continue;
            }
            try {
                if (manifest.kindEnum() == RecycleKindEnum.SNAPSHOT) {
                    if (restoreSnapshot(manifest, safeStrategy, messages)) {
                        restored++;
                    } else {
                        skipped++;
                    }
                } else {
                    RestoreModOutcome outcome = restoreMod(manifest, targetRoot, safeStrategy, messages);
                    if (outcome == RestoreModOutcome.SKIPPED) {
                        skipped++;
                    } else {
                        restored++;
                    }
                }
            } catch (Exception e) {
                failed++;
                messages.add(manifest.getTitle() + "：" + e.getMessage());
                log.warn("恢复回收站条目失败: {}", id, e);
            }
        }
        return RecycleRestoreResult.builder()
                .restored(restored)
                .skipped(skipped)
                .failed(failed)
                .messages(messages)
                .build();
    }

    @Override
    public int purge(List<String> ids) throws IOException {
        int removed = 0;
        for (String id : safeIds(ids)) {
            RecycleItemSummary summary = recycleItemRepository.findById(id);
            String payloadDir = summary == null ? recycleRoot().resolve(id).toString() : summary.getPayloadDir();
            try {
                deleteDirectory(Paths.get(payloadDir));
            } catch (IOException e) {
                log.warn("删除回收站目录失败: {}", payloadDir, e);
                continue;
            }
            try {
                recycleItemRepository.delete(id);
            } catch (Exception e) {
                log.warn("删除回收站索引失败: {}", id, e);
            }
            removed++;
        }
        return removed;
    }

    @Override
    public int purgeAll() throws IOException {
        int removed = 0;
        Path root = recycleRoot();
        if (Files.isDirectory(root)) {
            try (Stream<Path> stream = Files.list(root)) {
                for (Path dir : stream.filter(Files::isDirectory).toList()) {
                    try {
                        deleteDirectory(dir);
                        removed++;
                    } catch (IOException e) {
                        log.warn("删除回收站目录失败: {}", dir, e);
                    }
                }
            }
        }
        try {
            recycleItemRepository.deleteAll();
        } catch (Exception e) {
            log.warn("清空回收站索引失败", e);
        }
        return removed;
    }

    @Override
    public int purgeExpired(int retentionDays) throws IOException {
        if (retentionDays <= 0) {
            return 0;
        }
        LocalDateTime threshold = LocalDateTime.now().minusDays(retentionDays);
        List<String> expired = new ArrayList<>();
        for (RecycleItemSummary summary : recycleItemRepository.findAll()) {
            String deletedAt = summary.getDeletedAt();
            if (deletedAt == null || deletedAt.isBlank()) {
                continue;
            }
            try {
                if (LocalDateTime.parse(deletedAt).isBefore(threshold)) {
                    expired.add(summary.getId());
                }
            } catch (Exception e) {
                // 时间格式异常时不自动清理，避免误删
                log.warn("回收站条目的删除时间无法解析，跳过自动清理: {}", deletedAt);
            }
        }
        return expired.isEmpty() ? 0 : purge(expired);
    }

    // ==================== 恢复实现 ====================

    /** 恢复 Mod：处理冲突 → 移动文件 → 写回标签与 addonlist → 删除条目 */
    private RestoreModOutcome restoreMod(RecycleManifest manifest, String targetRoot,
                                         RecycleConflictStrategyEnum strategy, List<String> messages)
            throws IOException {
        Path entryDir = recycleRoot().resolve(manifest.getId());
        Path addonsRoot = resolveAddonsRoot(manifest, targetRoot);
        if (addonsRoot == null) {
            throw new IllegalStateException("原 addons 目录已失效，请指定恢复目录");
        }
        Path target = targetForMod(manifest, addonsRoot);
        if (Files.exists(target)) {
            if (strategy == RecycleConflictStrategyEnum.SKIP) {
                messages.add(manifest.getTitle() + "：目标已存在同名文件，已跳过");
                return RestoreModOutcome.SKIPPED;
            }
            target = applyConflict(manifest, target, strategy);
        }
        Files.createDirectories(target.getParent());

        String finalName = target.getFileName().toString();
        String sourceName = manifest.getOriginalName();
        // 主文件 + 伴随文件：名称可能因改名策略而变化，按基名批量映射
        for (RecycleManifest.PayloadFile file : safeFiles(manifest)) {
            Path from = entryDir.resolve(file.getName());
            if (!Files.isRegularFile(from)) {
                continue;
            }
            String targetName = file.isSidecar()
                    ? baseName(finalName) + suffixOf(file.getName(), baseName(sourceName))
                    : finalName;
            moveFile(from, target.getParent().resolve(targetName));
        }

        // 写回标签与隐藏状态，文件名可能已改
        RecycleManifest.ModPayload mod = manifest.getMod();
        if (mod != null) {
            try {
                tagIndexStore.save(finalName,
                        mod.getPrimaryTag() == null ? "" : mod.getPrimaryTag(),
                        mod.getSecondaryTags() == null ? List.of() : mod.getSecondaryTags());
                if (mod.isHidden()) {
                    tagIndexStore.setHidden(finalName, true);
                }
            } catch (Exception e) {
                log.warn("恢复标签失败: {}", finalName, e);
            }
        }

        // 写回 addonlist：改名恢复时替换条目名，位置与启用值沿用原值
        if (mod != null && mod.getLoadOrder() != null) {
            try {
                modLoadOrderService.insertEntry(addonsRoot.toString(), new ModLoadOrderEntry(
                        finalName, mod.getLoadOrder().getValue(), mod.getLoadOrder().getIndex()));
            } catch (Exception e) {
                log.warn("恢复 addonlist 条目失败: {}", finalName, e);
            }
        }

        // 按恢复后的真实路径重新登记身份，保证之后被外部改名时仍能认回
        registerIdentity(addonsRoot, target);

        removeEntry(entryDir, manifest.getId());
        messages.add(manifest.getTitle() + "：已恢复到 " + target);
        return RestoreModOutcome.RESTORED;
    }

    /**
     * 恢复后补写文件身份记录。
     *
     * <p>入站时已把旧身份删掉，这里必须按恢复后的真实路径重新登记；
     * 否则下次扫描时这个文件在身份表里不存在，虽然不会误报改名，
     * 但之后再被外部改名就认不回来了（标签会丢）。
     *
     * @param addonsRoot addons 根目录
     * @param file       恢复后的 VPK 绝对路径
     */
    private void registerIdentity(Path addonsRoot, Path file) {
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            BasicFileAttributes attrs = Files.readAttributes(file, BasicFileAttributes.class);
            Object key = attrs.fileKey();
            String fileKey = key == null || key.toString().isBlank() ? null : key.toString();
            modIdentityRepository.upsert(new ModIdentity(
                    fileKey,
                    file.getFileName().toString(),
                    file.toAbsolutePath().toString(),
                    attrs.size(),
                    attrs.lastModifiedTime().toMillis(),
                    attrs.creationTime().toMillis()));
        } catch (Exception e) {
            log.warn("恢复后登记文件身份失败: {}", file, e);
        }
    }

    /**
     * 恢复快照：目录移回快照根目录，重建索引后删除条目。
     *
     * @return true 已恢复；false 因冲突被跳过
     */
    private boolean restoreSnapshot(RecycleManifest manifest, RecycleConflictStrategyEnum strategy,
                                    List<String> messages) throws IOException {
        String snapshotId = manifest.getSnapshot().getSnapshotId();
        Path target = snapshotService.snapshotRoot().resolve(snapshotId);
        Path entryDir = recycleRoot().resolve(manifest.getId());
        Path sourceDir = entryDir.resolve(snapshotId);
        if (Files.exists(target)) {
            if (strategy == RecycleConflictStrategyEnum.SKIP) {
                messages.add(manifest.getTitle() + "：快照已存在，已跳过");
                return false;
            }
            if (strategy == RecycleConflictStrategyEnum.RENAME) {
                String renamed = snapshotId + "_" + newId().substring(0, 8);
                snapshotService.attach(sourceDir, renamed);
                removeEntry(entryDir, manifest.getId());
                messages.add(manifest.getTitle() + "：已改名恢复为 " + renamed);
                return true;
            }
            // 覆盖：先删除已有快照目录再恢复
            deleteDirectory(target);
        }
        snapshotService.attach(sourceDir, snapshotId);
        removeEntry(entryDir, manifest.getId());
        messages.add(manifest.getTitle() + "：快照已恢复");
        return true;
    }

    /** 应用冲突策略，返回最终目标路径 */
    private Path applyConflict(RecycleManifest manifest, Path target, RecycleConflictStrategyEnum strategy)
            throws IOException {
        if (strategy == RecycleConflictStrategyEnum.OVERWRITE) {
            // 覆盖同名 VPK 与伴随文件，不影响其他文件
            for (RecycleManifest.PayloadFile file : safeFiles(manifest)) {
                Path existing = target.getParent().resolve(file.isSidecar()
                        ? baseName(target.getFileName().toString()) + suffixOf(file.getName(), baseName(manifest.getOriginalName()))
                        : target.getFileName().toString());
                Files.deleteIfExists(existing);
            }
            return target;
        }
        // 改名恢复：原名 (1).vpk，序号递增直到不冲突
        String name = target.getFileName().toString();
        String base = baseName(name);
        String ext = name.substring(base.length());
        Path parent = target.getParent();
        int index = 1;
        Path candidate;
        do {
            candidate = parent.resolve(base + " (" + index + ")" + ext);
            index++;
        } while (Files.exists(candidate) && index < 1000);
        return candidate;
    }

    // ==================== 内部工具 ====================

    /**
     * 解析 Mod 展示名称：取 addoninfo 的 addontitle，缺失或解析失败时退回文件名。
     *
     * @param file     VPK 文件路径
     * @param fileName 文件名，作为兜底展示名称
     * @return 非空展示名称
     * 副作用：只读打开 VPK 读取 addoninfo，不修改文件。
     */
    private String resolveModTitle(Path file, String fileName) {
        try {
            String title = VpkParser.index(file).title();
            if (title != null && !title.isBlank()) {
                return title;
            }
        } catch (Exception e) {
            log.warn("解析 Mod 名称失败，回退文件名: {}", fileName, e);
        }
        return fileName;
    }

    /** 恢复结果的内部标记 */
    private enum RestoreModOutcome {
        RESTORED, SKIPPED
    }

    /** 目标位置：自定义目录时按原位置子目录归位 */
    private Path targetForMod(RecycleManifest manifest, Path addonsRoot) {
        String location = manifest.getOriginalLocation();
        String name = manifest.getOriginalName();
        if (ModLocationEnum.DISABLED.getValue().equalsIgnoreCase(location)) {
            return addonsRoot.resolve(ModLocationEnum.DISABLED.getValue()).resolve(name);
        }
        if (ModLocationEnum.WORKSHOP.getValue().equalsIgnoreCase(location)) {
            return addonsRoot.resolve(ModLocationEnum.WORKSHOP.getValue()).resolve(name);
        }
        return addonsRoot.resolve(name);
    }

    /** 解析目标 addons 根目录：优先用户指定，其次 manifest 记录的原目录（必须仍存在） */
    private Path resolveAddonsRoot(RecycleManifest manifest, String targetRoot) {
        if (targetRoot != null && !targetRoot.isBlank()) {
            Path custom = Paths.get(targetRoot).toAbsolutePath().normalize();
            return custom;
        }
        String original = manifest.getOriginalRoot();
        if (original == null || original.isBlank()) {
            return null;
        }
        Path root = Paths.get(original);
        return Files.isDirectory(root) ? root : null;
    }

    /**
     * 清理 Mod 在线索引：标签、addonlist 条目、解析缓存与文件身份。
     *
     * <p>身份记录必须删：文件已离开 addons，若保留旧记录，之后从回收站按改名恢复
     * （如 x.vpk → x (1).vpk）时会被识别成「外部改名」并误弹提示。
     *
     * @param addonDir 原 addons 根目录
     * @param fileName 原文件名
     * @param filePath 原文件绝对路径
     */
    private void cleanupModIndexes(String addonDir, String fileName, String filePath) {
        try {
            tagIndexStore.delete(fileName);
        } catch (Exception e) {
            log.warn("清理标签索引失败: {}", fileName, e);
        }
        try {
            modLoadOrderService.removeEntry(addonDir, fileName);
        } catch (Exception e) {
            log.warn("清理 addonlist 条目失败: {}", fileName, e);
        }
        try {
            modMetaRepository.deleteMeta(fileName.toLowerCase(Locale.ROOT));
        } catch (Exception e) {
            log.warn("清理解析缓存失败: {}", fileName, e);
        }
        try {
            modIdentityRepository.deleteByFilePath(filePath);
        } catch (Exception e) {
            log.warn("清理文件身份失败: {}", fileName, e);
        }
    }

    /**
     * 定位要删除的 Mod 文件。
     *
     * <p>根目录与 workshop 可能同时存在同名 VPK（工坊副本 + 已搬出的本地副本），
     * 只按文件名取「第一个命中」会删错文件。前端传了绝对路径就按路径精确定位，
     * 路径必须落在 addons 根目录、disabled 或 workshop 之内，防止越权删除任意文件。
     *
     * @param root     addons 根目录
     * @param fileName 文件名
     * @param filePath 文件绝对路径；可为空（老调用方按文件名兜底）
     * @return 磁盘上真实存在的文件
     * @throws IOException 文件不存在、路径越界或与文件名不一致
     */
    private Path resolveModSource(Path root, String fileName, String filePath) throws IOException {
        if (filePath == null || filePath.isBlank()) {
            return findModFile(root, fileName);
        }
        Path absoluteRoot = root.toAbsolutePath().normalize();
        Path candidate = Paths.get(filePath).toAbsolutePath().normalize();
        if (!candidate.startsWith(absoluteRoot)) {
            throw new IllegalArgumentException("文件路径不在 addons 目录下：" + filePath);
        }
        if (!candidate.getFileName().toString().equalsIgnoreCase(fileName)) {
            throw new IllegalArgumentException("文件路径与文件名不一致：" + filePath);
        }
        if (!Files.isRegularFile(candidate)) {
            throw new IOException("文件不存在：" + filePath);
        }
        return candidate;
    }

    /** 在 addons 三个位置查找文件 */
    private Path findModFile(Path root, String fileName) throws IOException {
        Path inRoot = root.resolve(fileName);
        if (Files.isRegularFile(inRoot)) {
            return inRoot;
        }
        Path inDisabled = root.resolve(ModLocationEnum.DISABLED.getValue()).resolve(fileName);
        if (Files.isRegularFile(inDisabled)) {
            return inDisabled;
        }
        Path inWorkshop = root.resolve(ModLocationEnum.WORKSHOP.getValue()).resolve(fileName);
        if (Files.isRegularFile(inWorkshop)) {
            return inWorkshop;
        }
        throw new IOException("文件不存在：" + fileName);
    }

    /** 由路径反推位置枚举 */
    private ModLocationEnum locationOf(Path root, Path file) {
        Path parent = file.getParent();
        if (parent.equals(root.resolve(ModLocationEnum.DISABLED.getValue()))) {
            return ModLocationEnum.DISABLED;
        }
        if (parent.equals(root.resolve(ModLocationEnum.WORKSHOP.getValue()))) {
            return ModLocationEnum.WORKSHOP;
        }
        return ModLocationEnum.ROOT;
    }

    /** 移动文件：优先原子移动，跨卷失败退化为复制 + 删除 */
    private void moveFile(Path source, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
            Files.deleteIfExists(source);
        }
    }

    /** 写 manifest.json */
    private void writeManifest(Path entryDir, RecycleManifest manifest) throws IOException {
        objectMapper.writerWithDefaultPrettyPrinter()
                .writeValue(entryDir.resolve(MANIFEST_FILE).toFile(), manifest);
    }

    /** 读 manifest.json；不存在或损坏返回 null */
    private RecycleManifest readManifest(Path entryDir) {
        Path file = entryDir.resolve(MANIFEST_FILE);
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            return objectMapper.readValue(file.toFile(), RecycleManifest.class);
        } catch (Exception e) {
            log.warn("读取回收站清单失败: {}", file, e);
            return null;
        }
    }

    /** 按条目 ID 读 manifest；索引缺失时直接用目录名兜底 */
    private RecycleManifest readManifestById(String id) {
        RecycleItemSummary summary = recycleItemRepository.findById(id);
        Path entryDir = summary == null || summary.getPayloadDir() == null
                ? recycleRoot().resolve(id)
                : Paths.get(summary.getPayloadDir());
        return readManifest(entryDir);
    }

    /** 写入索引 */
    private void saveIndex(Path entryDir, RecycleManifest manifest) {
        try {
            recycleItemRepository.upsert(RecycleItemSummary.builder()
                    .id(manifest.getId())
                    .kind(manifest.kindEnum())
                    .title(manifest.getTitle())
                    .originalName(manifest.getOriginalName())
                    .originalPath(manifest.getOriginalPath())
                    .originalLocation(manifest.getOriginalLocation())
                    .originalRoot(manifest.getOriginalRoot())
                    .sizeBytes(manifest.getSizeBytes())
                    .fileCount(manifest.getFileCount())
                    .payloadDir(entryDir.toAbsolutePath().toString())
                    .deletedAt(manifest.getDeletedAt())
                    // 索引行新建时没有原始创建时间：用移入回收站时间代替，保证时间排序可用
                    .createdAt(manifest.getDeletedAt())
                    .updatedAt(manifest.getDeletedAt())
                    .build());
        } catch (Exception e) {
            // 索引只是加速层，写失败不影响条目本体；下次列表可按目录重建
            log.warn("写入回收站索引失败: {}", manifest.getId(), e);
        }
    }

    /** 删除条目目录与索引 */
    private void removeEntry(Path entryDir, String id) {
        try {
            deleteDirectory(entryDir);
        } catch (IOException e) {
            log.warn("删除回收站条目目录失败: {}", entryDir, e);
        }
        try {
            recycleItemRepository.delete(id);
        } catch (Exception e) {
            log.warn("删除回收站索引失败: {}", id, e);
        }
    }

    /** 递归删除目录 */
    private void deleteDirectory(Path dir) throws IOException {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (Stream<Path> stream = Files.walk(dir)) {
            List<Path> paths = stream.sorted(Comparator.reverseOrder()).toList();
            for (Path path : paths) {
                Files.deleteIfExists(path);
            }
        }
    }

    /** 尽力删除目录，不抛异常 */
    private void deleteDirectoryQuietly(Path dir) {
        try {
            deleteDirectory(dir);
        } catch (IOException ignored) {
            // 清理失败不影响主流程
        }
    }

    /** 条目文件列表；manifest 中为空时返回空列表 */
    private List<RecycleManifest.PayloadFile> safeFiles(RecycleManifest manifest) {
        return manifest.getFiles() == null ? List.of() : manifest.getFiles();
    }

    /** 过滤空 ID，去重 */
    private List<String> safeIds(List<String> ids) {
        List<String> result = new ArrayList<>();
        if (ids == null) {
            return result;
        }
        for (String id : ids) {
            if (id != null && !id.isBlank() && !result.contains(id)) {
                result.add(id);
            }
        }
        return result;
    }

    /** 生成条目 ID：时间戳 + 随机串 */
    private String newId() {
        return "rc_" + LocalDateTime.now().format(ID_FORMATTER) + "_"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    /** 去掉扩展名的基名 */
    private String baseName(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(FileTypeConstants.vpk())) {
            return fileName.substring(0, fileName.length() - FileTypeConstants.vpk().length());
        }
        return fileName;
    }

    /** 取文件名的扩展名（含点）；与基名不匹配时返回空串 */
    private String suffixOf(String fileName, String base) {
        if (fileName.length() > base.length() && fileName.startsWith(base)) {
            return fileName.substring(base.length()).toLowerCase(Locale.ROOT);
        }
        return "";
    }
}
