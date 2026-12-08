package net.kick.bis.domain.snapshot.service;

/*
 * 文件职责：Mod 快照的创建、列表、改名、删除、恢复计划与恢复执行（filename / full 两类快照）。
 * 所属层：领域层（domain），被 trigger 层 SnapshotController 调用。
 * 关键依赖：Jackson（manifest.json）、ZipOutputStream/ZipInputStream、MessageDigest(SHA-256)。
 * 数据流：addons 根目录 → 数据目录下的 snapshots/<id>/（manifest.json + 可选 payload.zip）；
 *         恢复时 plan 只读计算，restore 才真正移动/覆盖文件，失败按 undoMoves 逆序回滚。
 */

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.snapshot.adapter.repository.ISnapshotIndexRepository;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotRestoreAction;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotRestorePlan;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotRestoreResult;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotSummary;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotProgress;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotManifest;
import net.kick.bis.types.common.DataDirs;
import net.kick.bis.types.common.FileTypeConstants;
import net.kick.bis.types.enums.ModLocationEnum;
import net.kick.bis.types.enums.SnapshotRestoreActionKindEnum;
import net.kick.bis.types.enums.SnapshotSortEnum;
import net.kick.bis.types.enums.SnapshotTypeEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Mod 快照服务。
 *
 * <p>两种快照：
 * - filename：只记录 addons 根目录的 VPK 文件名，恢复时把文件在根目录/disabled 之间搬移
 * - full：把根目录 VPK、同名图片/meta、addonlist.txt 打成 payload.zip，带 SHA-256 校验
 *
 * <p>快照存放在数据目录下的 snapshots/，清单为 manifest.json；
 * 摘要索引写入 SQLite 的 snapshot 表，列表优先读索引，目录缺失时才回退扫描。
 * 恢复流程：先算计划（不碰文件）→ 用户确认 → 执行；执行前把将被覆盖的文件备份到
 * .restore-backup-<时间戳>，失败可回滚。
 *
 * <p>生命周期：Spring 单例（@Service）。
 * 线程安全：本类无锁；并发创建/恢复会同时移动 addons 下文件而互相破坏，需由调用方串行化。
 *
 * <p>持有的可变状态：{@link #defaultSnapshotRoot}（final 路径）与 ObjectMapper；无业务缓存。
 */
@Slf4j
@Service
public class SnapshotService implements ISnapshotService {

    private static final int SCHEMA_VERSION = 1;
    private static final String[] SIDECAR_EXTENSIONS = {
            FileTypeConstants.jpg(),
            FileTypeConstants.jpeg(),
            FileTypeConstants.png(),
            FileTypeConstants.gif(),
            FileTypeConstants.meta()
    };

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Path defaultSnapshotRoot;

    @Autowired
    private ISnapshotIndexRepository snapshotIndexRepository;

    /** 进度发布器：没有订阅者时实现方会静默忽略，不影响创建流程 */
    @Autowired(required = false)
    private ISnapshotEventPublisher eventPublisher;

    /** 默认构造：快照根目录跟随数据目录（见 DataDirs.snapshots）。 */
    public SnapshotService() {
        this(DataDirs.snapshots());
    }

    /** 允许指定快照根目录（单元测试/自定义位置）。 */
    public SnapshotService(Path snapshotRoot) {
        this.defaultSnapshotRoot = snapshotRoot;
    }

    /**
     * 返回快照根目录（不保证已存在）。
     *
     * @return 快照根目录路径
     * 副作用：无（不创建目录）
     */
    @Override
    public Path snapshotRoot() {
        return defaultSnapshotRoot;
    }

    /**
     * 列出全部快照（兼容旧调用：按创建时间倒序）。
     *
     * @return 快照摘要；清单损坏的目录以 corrupt=true 返回而非整体失败
     */
    @Override
    public List<SnapshotSummary> list() {
        return list(SnapshotSortEnum.CREATED_AT, false);
    }

    /**
     * 列出全部快照，并按指定字段排序。
     *
     * <p>优先读 snapshot 索引表；索引为空或与磁盘目录不一致时回退扫描目录并回写索引，
     * 保证手工删除/拷贝快照目录后列表仍然正确。
     *
     * @param sort      排序字段：名称 / 创建时间 / 更新时间；null 按创建时间
     * @param ascending true 正序 / false 倒序；时间缺失的条目固定排最后
     * @return 快照摘要；清单损坏的目录以 corrupt=true 返回而非整体失败
     * @throws IllegalStateException 读取快照根目录失败
     * 副作用：只读目录；索引缺失或失效时写入 snapshot 表
     */
    @Override
    public List<SnapshotSummary> list(SnapshotSortEnum sort, boolean ascending) {
        Path root = snapshotRoot();
        if (!Files.isDirectory(root)) {
            return new ArrayList<>();
        }
        List<String> diskIds = listSnapshotIds(root);
        List<SnapshotSummary> indexed = readIndexSafely();
        List<SnapshotSummary> result = null;
        if (!indexed.isEmpty() && indexed.size() == diskIds.size()) {
            List<SnapshotSummary> candidates = new ArrayList<>();
            for (SnapshotSummary summary : indexed) {
                if (diskIds.contains(summary.getId()) && Files.isDirectory(root.resolve(summary.getId()))) {
                    candidates.add(summary);
                }
            }
            if (candidates.size() == indexed.size()) {
                result = candidates;
            }
        }
        if (result == null) {
            result = rebuildIndex(root, diskIds);
        }
        fillUpdatedAt(result);
        sortSnapshots(result, sort, ascending);
        return result;
    }

    /**
     * 按请求的列表顺序排序。
     *
     * <p>时间字段缺失的条目固定排在最后；反向只作用于排序主键，名称作为稳定的兜底条件。
     *
     * @param summaries 待排序列表（原地排序）
     * @param sort      排序字段；null 时按创建时间
     * @param ascending true 正序 / false 倒序
     */
    private void sortSnapshots(List<SnapshotSummary> summaries, SnapshotSortEnum sort, boolean ascending) {
        SnapshotSortEnum field = sort == null ? SnapshotSortEnum.CREATED_AT : sort;
        int dir = ascending ? 1 : -1;
        Comparator<SnapshotSummary> byName = (a, b) ->
                dir * compareNullable(a.getName(), b.getName());
        if (field == SnapshotSortEnum.NAME) {
            summaries.sort(byName);
            return;
        }
        if (field == SnapshotSortEnum.UPDATED_AT) {
            summaries.sort((a, b) -> {
                Long at = a.getUpdatedAt();
                Long bt = b.getUpdatedAt();
                if (at == null && bt == null) {
                    return byName.compare(a, b);
                }
                if (at == null) {
                    return 1;
                }
                if (bt == null) {
                    return -1;
                }
                int cmp = dir * Long.compare(at, bt);
                return cmp != 0 ? cmp : byName.compare(a, b);
            });
            return;
        }
        summaries.sort((a, b) -> {
            String at = a.getCreatedAt();
            String bt = b.getCreatedAt();
            if (at == null && bt == null) {
                return byName.compare(a, b);
            }
            if (at == null) {
                return 1;
            }
            if (bt == null) {
                return -1;
            }
            int cmp = dir * at.compareTo(bt);
            return cmp != 0 ? cmp : byName.compare(a, b);
        });
    }

    /** 两个可空字符串比较：null 视为最小，避免排序时抛 NPE */
    private int compareNullable(String a, String b) {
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

    /**
     * 填充展示用的最后更新时间。
     *
     * <p>该字段不写入 snapshot 索引表：目录被外部改动时下次列表即可反映最新时间。
     * 读取失败的条目保持 null，前端排序时会把它们放在最后。
     *
     * @param summaries 快照摘要列表
     * 副作用：只读文件系统元数据
     */
    private void fillUpdatedAt(List<SnapshotSummary> summaries) {
        for (SnapshotSummary summary : summaries) {
            summary.setUpdatedAt(lastModifiedMillis(summary.getDirectory()));
        }
    }

    /**
     * 读取快照目录的最后修改时间。
     *
     * <p>目录 mtime 只反映增删条目，重命名会改写 manifest.json，
     * 因此取目录与 manifest 中较新的一个作为「更新时间」。
     *
     * @param directory 快照目录绝对路径
     * @return epoch 毫秒；路径为空或读取失败返回 null
     */
    private Long lastModifiedMillis(String directory) {
        if (directory == null || directory.isBlank()) {
            return null;
        }
        Path dir = Paths.get(directory);
        try {
            long updated = Files.getLastModifiedTime(dir).toMillis();
            Path manifest = dir.resolve("manifest" + FileTypeConstants.json());
            if (Files.isRegularFile(manifest)) {
                updated = Math.max(updated, Files.getLastModifiedTime(manifest).toMillis());
            }
            return updated;
        } catch (IOException e) {
            log.debug("读取快照更新时间失败: {}", directory, e);
            return null;
        }
    }

    /** 扫描目录重建索引：读取每个 manifest 并回写 snapshot 表 */
    private List<SnapshotSummary> rebuildIndex(Path root, List<String> diskIds) {
        List<SnapshotSummary> result = new ArrayList<>();
        for (String id : diskIds) {
            Path dir = root.resolve(id);
            try {
                SnapshotManifest manifest = readManifest(dir);
                SnapshotSummary summary = SnapshotSummary.builder()
                        .id(manifest.getId())
                        .name(manifest.getName())
                        .type(SnapshotTypeEnum.fromValue(manifest.getType()))
                        .createdAt(manifest.getCreatedAt())
                        .sourceRoot(manifest.getSourceRoot())
                        .itemCount(manifest.getItems() == null ? 0 : manifest.getItems().size())
                        .totalBytes(directorySize(dir))
                        .directory(dir.toString())
                        .hasAddonList(manifest.getAddonList() != null && manifest.getAddonList().isExists())
                        .build();
                result.add(summary);
                saveIndexSafely(summary);
            } catch (Exception e) {
                result.add(SnapshotSummary.builder()
                        .id(id).name(id).directory(dir.toString())
                        .corrupt(true).error(e.getMessage()).build());
            }
        }
        cleanupIndexSafely(diskIds);
        return result;
    }

    /** 列出快照根目录下所有合法快照 ID（排除 .staging 等不符合 ID 规则的隐藏目录） */
    private List<String> listSnapshotIds(Path root) {
        List<String> ids = new ArrayList<>();
        try (Stream<Path> dirs = Files.list(root)) {
            for (Path dir : dirs.filter(Files::isDirectory).toList()) {
                String id = dir.getFileName().toString();
                if (isSnapshotId(id)) {
                    ids.add(id);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("读取快照目录失败: " + e.getMessage(), e);
        }
        return ids;
    }

    /** 索引读写都做异常隔离：索引不可用不应导致快照功能整体失效 */
    private List<SnapshotSummary> readIndexSafely() {
        if (snapshotIndexRepository == null) {
            return new ArrayList<>();
        }
        try {
            return snapshotIndexRepository.findAll();
        } catch (Exception e) {
            log.warn("读取快照索引失败，回退扫描目录", e);
            return new ArrayList<>();
        }
    }

    private void saveIndexSafely(SnapshotSummary summary) {
        if (snapshotIndexRepository == null) {
            return;
        }
        try {
            snapshotIndexRepository.upsert(summary);
        } catch (Exception e) {
            log.warn("写入快照索引失败: {}", summary.getId(), e);
        }
    }

    private void cleanupIndexSafely(List<String> diskIds) {
        if (snapshotIndexRepository == null || diskIds.isEmpty()) {
            return;
        }
        try {
            snapshotIndexRepository.deleteExcept(diskIds);
        } catch (Exception e) {
            log.warn("清理快照索引失败", e);
        }
    }

    /**
     * 创建快照：在临时目录生成清单与 payload 后原子移动到正式目录，失败时清理临时目录。
     *
     * @param addonsRoot addons 根目录
     * @param name       快照名称（会被清洗：非法字符替换、限长 80）
     * @param type       快照类型（仅文件名 / 完整文件）
     * @return 新建快照的摘要
     * @throws IllegalArgumentException 名称非法
     * @throws IllegalStateException 创建/写盘/移动失败
     * 副作用：在快照根目录创建 snap_ 前缀目录；full 类型会读取 addons 文件并写 payload.zip
     */
    @Override
    public SnapshotSummary create(Path addonsRoot, String name, SnapshotTypeEnum type) {
        String cleaned = sanitizeName(name);
        Path root = snapshotRoot();
        try {
            Files.createDirectories(root);
            String id = newSnapshotId();
            Path tmpDir = Files.createTempDirectory(root, ".creating-");
            try {
                publishProgress("preparing", "正在读取 addons 目录…", 0, 0, 0, 0, null);
                SnapshotManifest manifest = type == SnapshotTypeEnum.FILENAME
                        ? buildFilenameManifest(addonsRoot, id, cleaned)
                        : buildFullManifest(addonsRoot, id, cleaned, tmpDir);
                publishProgress("writing", "正在写入快照清单…",
                        manifest.getItems().size(), manifest.getItems().size(),
                        manifest.getTotalBytes(), manifest.getTotalBytes(), null);
                writeManifest(tmpDir, manifest);
                if (manifest.getAddonList().isExists()) {
                    Files.copy(addonListPath(addonsRoot), tmpDir.resolve("addonlist" + FileTypeConstants.txt()),
                            StandardCopyOption.REPLACE_EXISTING);
                }
                Files.move(tmpDir, root.resolve(id), StandardCopyOption.ATOMIC_MOVE);
                log.info("快照创建完成: {} [{}] {} 个文件", cleaned, type.getValue(), manifest.getItems().size());
                SnapshotSummary summary = SnapshotSummary.builder()
                        .id(id).name(cleaned).type(type)
                        .createdAt(manifest.getCreatedAt())
                        .sourceRoot(manifest.getSourceRoot())
                        .itemCount(manifest.getItems().size())
                        .totalBytes(directorySize(root.resolve(id)))
                        .directory(root.resolve(id).toString())
                        .hasAddonList(manifest.getAddonList().isExists())
                        .build();
                saveIndexSafely(summary);
                publishProgress("done", "快照创建完成",
                        summary.getItemCount(), summary.getItemCount(),
                        summary.getTotalBytes(), summary.getTotalBytes(), null);
                return summary;
            } finally {
                if (Files.exists(tmpDir)) {
                    deleteDirectory(tmpDir);
                }
            }
        } catch (IOException e) {
            publishProgress("failed", "创建快照失败", 0, 0, 0, 0, e.getMessage());
            throw new IllegalStateException("创建快照失败: " + e.getMessage(), e);
        } catch (RuntimeException e) {
            publishProgress("failed", "创建快照失败", 0, 0, 0, 0, e.getMessage());
            throw e;
        }
    }

    /**
     * 上报一次进度；无发布器或发布失败都不影响主流程。
     *
     * @param stage          阶段标识
     * @param message        中文描述
     * @param current        已完成条目数
     * @param total          总条目数
     * @param processedBytes 已处理字节
     * @param totalBytes     总字节
     * @param error          失败信息，成功时为 null
     * 副作用：向订阅的前端广播一条 SSE 事件
     */
    private void publishProgress(String stage, String message, int current, int total,
                                 long processedBytes, long totalBytes, String error) {
        if (eventPublisher == null) {
            return;
        }
        SnapshotProgress progress = new SnapshotProgress();
        progress.setStage(stage);
        progress.setMessage(message);
        progress.setCurrent(current);
        progress.setTotal(total);
        progress.setProcessedBytes(processedBytes);
        progress.setTotalBytes(totalBytes);
        progress.setError(error);
        // 有确定总数时按条目算百分比；unknown 阶段（如初次读取目录）由前端按阶段推进
        if (total > 0) {
            progress.setPercent(Math.min(100, (int) Math.round(current * 100.0 / total)));
        } else if ("done".equals(stage)) {
            progress.setPercent(100);
        }
        try {
            eventPublisher.publish(progress);
        } catch (Exception e) {
            // 进度推送失败不应影响快照创建
            log.debug("快照进度推送失败: {}", e.getMessage());
        }
    }

    /**
     * 重命名快照（只修改 manifest 中的 name，不移动目录）。
     *
     * @param id   快照 ID
     * @param name 新名称（会被清洗）
     * @throws IllegalArgumentException ID 非法/快照不存在/名称非法
     * @throws IllegalStateException 读取或写入清单失败
     * 副作用：覆盖写 manifest.json
     */
    @Override
    public void rename(String id, String name) {
        Path dir = resolve(id);
        SnapshotManifest manifest = readManifest(dir);
        manifest.setName(sanitizeName(name));
        writeManifest(dir, manifest);
        // 索引只存摘要，改名后同步刷新；其余字段保持原值
        SnapshotSummary summary = SnapshotSummary.builder()
                .id(manifest.getId())
                .name(manifest.getName())
                .type(SnapshotTypeEnum.fromValue(manifest.getType()))
                .createdAt(manifest.getCreatedAt())
                .sourceRoot(manifest.getSourceRoot())
                .itemCount(manifest.getItems() == null ? 0 : manifest.getItems().size())
                .totalBytes(directorySize(dir))
                .directory(dir.toString())
                .hasAddonList(manifest.getAddonList() != null && manifest.getAddonList().isExists())
                .build();
        saveIndexSafely(summary);
    }

    /**
     * 把快照目录移出快照根目录并删除索引（供回收站调用）。
     *
     * @param id        快照 ID
     * @param targetDir 目标目录（已存在，且不能与快照目录相同）
     * @throws IllegalArgumentException ID 非法/快照不存在
     * @throws IllegalStateException    移动失败
     * 副作用：移动磁盘目录；逻辑删除 snapshot 索引
     */
    @Override
    public void detach(String id, Path targetDir) {
        Path dir = resolve(id);
        if (targetDir == null) {
            throw new IllegalArgumentException("目标目录不能为空");
        }
        if (dir.equals(targetDir.toAbsolutePath().normalize())) {
            throw new IllegalArgumentException("目标目录不能与快照目录相同");
        }
        try {
            Files.move(dir, targetDir);
            if (snapshotIndexRepository != null) {
                try {
                    snapshotIndexRepository.delete(id);
                } catch (Exception e) {
                    // 索引删除失败不影响目录已移走；下次 list 会按磁盘重建
                    log.warn("删除快照索引失败: {}", id, e);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("移出快照失败: " + e.getMessage(), e);
        }
        log.info("快照已移出: {} -> {}", dir, targetDir);
    }

    /**
     * 把快照目录移回快照根目录并重建索引。
     *
     * @param sourceDir 移入时的快照目录
     * @param targetId  目标快照 ID（目录名）
     * @throws IllegalArgumentException 清单非法或目标已存在
     * @throws IllegalStateException    移动失败
     * 副作用：移动磁盘目录；写入 snapshot 索引
     */
    @Override
    public void attach(Path sourceDir, String targetId) {
        if (sourceDir == null || !Files.isDirectory(sourceDir)) {
            throw new IllegalArgumentException("快照目录不存在: " + sourceDir);
        }
        if (!isSnapshotId(targetId)) {
            throw new IllegalArgumentException("无效的快照 ID: " + targetId);
        }
        Path target = snapshotRoot().resolve(targetId);
        if (Files.exists(target)) {
            throw new IllegalArgumentException("快照已存在: " + targetId);
        }
        try {
            Files.createDirectories(snapshotRoot());
            Files.move(sourceDir, target);
        } catch (IOException e) {
            throw new IllegalStateException("恢复快照失败: " + e.getMessage(), e);
        }
        try {
            SnapshotManifest manifest = readManifest(target);
            // 改名恢复时目录名与清单 ID 必须一致，否则下次按目录重建索引会失配
            if (!targetId.equals(manifest.getId())) {
                manifest.setId(targetId);
                writeManifest(target, manifest);
            }
            saveIndexSafely(SnapshotSummary.builder()
                    .id(targetId)
                    .name(manifest.getName())
                    .type(SnapshotTypeEnum.fromValue(manifest.getType()))
                    .createdAt(manifest.getCreatedAt())
                    .sourceRoot(manifest.getSourceRoot())
                    .itemCount(manifest.getItems() == null ? 0 : manifest.getItems().size())
                    .totalBytes(directorySize(target))
                    .directory(target.toString())
                    .hasAddonList(manifest.getAddonList() != null && manifest.getAddonList().isExists())
                    .build());
        } catch (Exception e) {
            log.warn("重建快照索引失败: {}", targetId, e);
        }
        log.info("快照已恢复: {} -> {}", sourceDir, target);
    }

    /**
     * 读取快照摘要（不移动目录）。
     *
     * @param id 快照 ID
     * @return 摘要
     * @throws IllegalArgumentException ID 非法/快照不存在
     * 副作用：只读目录并统计体积
     */
    @Override
    public SnapshotSummary summaryOf(String id) {
        Path dir = resolve(id);
        SnapshotManifest manifest = readManifest(dir);
        return SnapshotSummary.builder()
                .id(manifest.getId())
                .name(manifest.getName())
                .type(SnapshotTypeEnum.fromValue(manifest.getType()))
                .createdAt(manifest.getCreatedAt())
                .sourceRoot(manifest.getSourceRoot())
                .itemCount(manifest.getItems() == null ? 0 : manifest.getItems().size())
                .totalBytes(directorySize(dir))
                .directory(dir.toString())
                .hasAddonList(manifest.getAddonList() != null && manifest.getAddonList().isExists())
                .build();
    }

    // ==================== 恢复计划 ====================

    /**
     * 生成恢复计划：只比对文件，不修改磁盘；返回每个文件的操作与阻断项。
     *
     * @param addonsRoot addons 根目录
     * @param id         快照 ID
     * @return 计划（executable = 无阻断项），含 skip/enable/restore/disable/missing 各类动作
     * @throws IllegalArgumentException ID 非法/快照不存在/清单文件名非法/清单类型未知
     * @throws IllegalStateException 读取清单、读取目录或备份包失败
     * 副作用：只读（会计算现有文件哈希、枚举 zip 条目）
     */
    @Override
    public SnapshotRestorePlan plan(Path addonsRoot, String id) {
        Path dir = resolve(id);
        SnapshotManifest manifest = readManifest(dir);
        SnapshotTypeEnum type = SnapshotTypeEnum.fromValue(manifest.getType());
        Path disabledDir = addonsRoot.resolve(ModLocationEnum.DISABLED.getValue());
        SnapshotRestorePlan plan = SnapshotRestorePlan.builder()
                .snapshotId(id).type(type)
                .actions(new ArrayList<>()).blockers(new ArrayList<>()).warnings(new ArrayList<>())
                .build();

        Map<String, Path> rootIndex = indexDirectory(addonsRoot);
        Map<String, Path> disabledIndex = indexDirectory(disabledDir);
        Set<String> desired = new LinkedHashSet<>();
        Path payloadZip = dir.resolve("payload" + FileTypeConstants.zip());
        Set<String> zipEntries = type == SnapshotTypeEnum.FULL && Files.isRegularFile(payloadZip)
                ? zipEntryNames(payloadZip) : Set.of();
        if (type == SnapshotTypeEnum.FULL && !Files.isRegularFile(payloadZip)) {
            plan.getBlockers().add("快照缺少 payload.zip");
        }

        int totalItems = manifest.getItems().size();
        int checkedItems = 0;
        for (SnapshotManifest.Item item : manifest.getItems()) {
            checkedItems++;
            // 完整备份要逐个比对 SHA-256，文件大时很慢；逐条上报让前端进度条有反馈
            publishProgress("checking", "正在检查 " + item.getName(), checkedItems, totalItems, 0, 0, null);
            String nameProblem = validateName(item.getName());
            if (nameProblem != null) {
                plan.getBlockers().add(nameProblem);
                continue;
            }
            desired.add(item.getName().toLowerCase(Locale.ROOT));
            Path rootPath = addonsRoot.resolve(item.getName());
            Path disabledPath = disabledDir.resolve(item.getName());

            if (type == SnapshotTypeEnum.FILENAME) {
                if (rootIndex.containsKey(lower(item.getName()))) {
                    plan.getActions().add(action(SnapshotRestoreActionKindEnum.SKIP, item.getName(), item.getName(), "根目录已存在同名文件", sizeOf(rootPath)));
                    plan.setSkipCount(plan.getSkipCount() + 1);
                } else if (disabledIndex.containsKey(lower(item.getName()))) {
                    plan.getActions().add(action(SnapshotRestoreActionKindEnum.ENABLE, item.getName(), item.getName(), "从 disabled 恢复到根目录", sizeOf(disabledPath)));
                    plan.setEnableCount(plan.getEnableCount() + 1);
                    // 伴随文件（同名 .jpg/.png/.meta 等）跟着 VPK 一起从 disabled 移回，否则预览会丢失
                    for (String companion : sidecarNames(disabledDir, baseName(item.getName()))) {
                        plan.getActions().add(action(SnapshotRestoreActionKindEnum.ENABLE, item.getName(), companion, "同步恢复伴随文件", sizeOf(disabledDir.resolve(companion))));
                    }
                } else {
                    plan.getActions().add(action(SnapshotRestoreActionKindEnum.MISSING, item.getName(), item.getName(), "根目录和 disabled 中均未找到，无法恢复", 0L));
                    plan.setMissingCount(plan.getMissingCount() + 1);
                }
                continue;
            }

            // 完整备份：校验 zip 与哈希
            String entry = "addons/" + item.getName();
            if (!zipEntries.contains(entry)) {
                plan.getBlockers().add("完整备份中缺少文件: " + item.getName());
                continue;
            }
            if (Files.isRegularFile(rootPath) && hashEquals(rootPath, item.getSha256())) {
                plan.getActions().add(action(SnapshotRestoreActionKindEnum.SKIP, item.getName(), item.getName(), "内容与快照一致，无需恢复", item.getSize()));
                plan.setSkipCount(plan.getSkipCount() + 1);
            } else {
                plan.getActions().add(action(SnapshotRestoreActionKindEnum.RESTORE, item.getName(), item.getName(), "从完整备份还原文件", item.getSize()));
                plan.setRestoreCount(plan.getRestoreCount() + 1);
            }
            for (SnapshotManifest.Sidecar sidecar : item.getSidecars()) {
                if (!zipEntries.contains("addons/" + sidecar.getName())) {
                    plan.getBlockers().add("完整备份中缺少伴随文件: " + sidecar.getName());
                    continue;
                }
                // 伴随文件同样要比对哈希：否则即使磁盘上已和快照一致，预览也会一直显示「还原」
                Path sidecarPath = addonsRoot.resolve(sidecar.getName());
                if (Files.isRegularFile(sidecarPath) && hashEquals(sidecarPath, sidecar.getSha256())) {
                    plan.getActions().add(action(SnapshotRestoreActionKindEnum.SKIP, item.getName(), sidecar.getName(),
                            "内容与快照一致，无需恢复", sidecar.getSize()));
                    plan.setSkipCount(plan.getSkipCount() + 1);
                } else {
                    plan.getActions().add(action(SnapshotRestoreActionKindEnum.RESTORE, item.getName(), sidecar.getName(),
                            "从完整备份还原伴随文件", sidecar.getSize()));
                    plan.setRestoreCount(plan.getRestoreCount() + 1);
                }
            }
        }

        // 根目录中不在快照里的 VPK：恢复时移到 disabled
        for (Map.Entry<String, Path> entry : rootIndex.entrySet()) {
            String fileName = entry.getKey();
            if (!fileName.endsWith(FileTypeConstants.vpk()) || desired.contains(fileName)) {
                continue;
            }
            Path path = entry.getValue();
            boolean collision = disabledIndex.containsKey(fileName);
            plan.getActions().add(action(SnapshotRestoreActionKindEnum.DISABLE, path.getFileName().toString(), path.getFileName().toString(),
                    collision ? "不在快照中，将移到 disabled/.duplicates" : "不在快照中，将移到 disabled",
                    sizeOf(path)));
            plan.setDisableCount(plan.getDisableCount() + 1);
        }

        plan.setExecutable(plan.getBlockers().isEmpty());
        publishProgress("planned", "检查完成", totalItems, totalItems, 0, 0, null);
        return plan;
    }

    // ==================== 执行恢复 ====================

    /**
     * 按计划执行恢复：覆盖前先备份到 .restore-backup，任一步失败则逆序回滚。
     *
     * @param addonsRoot addons 根目录
     * @param id         快照 ID
     * @return 恢复统计（启用/禁用/还原/缺失数与逐条消息）
     * @throws IllegalArgumentException ID 非法/快照不存在
     * @throws IllegalStateException 计划不可执行（含阻断项）或执行失败（已尝试回滚）
     * 副作用：移动/覆盖 addons 下 VPK 与伴随文件，full 类型可能覆盖 addonlist.txt
     */
    @Override
    public SnapshotRestoreResult restore(Path addonsRoot, String id) {
        Path dir = resolve(id);
        SnapshotManifest manifest = readManifest(dir);
        SnapshotRestorePlan plan = plan(addonsRoot, id);
        if (!plan.isExecutable()) {
            throw new IllegalStateException("恢复被阻止: " + String.join("；", plan.getBlockers()));
        }
        Path disabledDir = addonsRoot.resolve(ModLocationEnum.DISABLED.getValue());
        Path backupDir = snapshotRoot().resolve(".restore-backup-" + System.currentTimeMillis());
        List<Path[]> undoMoves = new ArrayList<>();
        SnapshotRestoreResult result = SnapshotRestoreResult.builder()
                .snapshotId(id).messages(new ArrayList<>()).build();
        try {
            Files.createDirectories(disabledDir);
            if (SnapshotTypeEnum.fromValue(manifest.getType()) == SnapshotTypeEnum.FILENAME) {
                executeFilenameRestore(addonsRoot, disabledDir, manifest, plan, undoMoves, result);
            } else {
                executeFullRestore(addonsRoot, disabledDir, dir, manifest, plan, backupDir, undoMoves, result);
            }
            publishProgress("done", "恢复完成",
                    result.getEnabled() + result.getDisabled() + result.getRestored() + result.getMissing(),
                    result.getEnabled() + result.getDisabled() + result.getRestored() + result.getMissing(),
                    0, 0, null);
            log.info("快照恢复完成: {}，启用 {}，禁用 {}，还原 {}，缺失 {}",
                    id, result.getEnabled(), result.getDisabled(), result.getRestored(), result.getMissing());
            return result;
        } catch (Exception e) {
            log.error("快照恢复失败，开始回滚: {}", id, e);
            for (int i = undoMoves.size() - 1; i >= 0; i--) {
                Path[] move = undoMoves.get(i);
                try {
                    if (Files.exists(move[1])) {
                        Files.createDirectories(move[0].getParent());
                        Files.move(move[1], move[0], StandardCopyOption.REPLACE_EXISTING);
                    }
                } catch (IOException rollbackError) {
                    log.error("回滚失败: {}", move[1], rollbackError);
                }
            }
            publishProgress("failed", "恢复失败", 0, 0, 0, 0, e.getMessage());
            throw new IllegalStateException("恢复失败，已回滚: " + e.getMessage(), e);
        } finally {
            deleteQuietly(backupDir);
        }
    }    private void executeFilenameRestore(Path addonsRoot, Path disabledDir, SnapshotManifest manifest,
                                        SnapshotRestorePlan plan, List<Path[]> undoMoves,
                                        SnapshotRestoreResult result) throws IOException {
        int total = manifest.getItems().size();
        int done = 0;
        for (SnapshotManifest.Item item : manifest.getItems()) {
            done++;
            publishProgress("restoring", "正在恢复 " + item.getName(), done, total, 0, 0, null);
            Path rootPath = addonsRoot.resolve(item.getName());
            Path disabledPath = disabledDir.resolve(item.getName());
            if (Files.isRegularFile(rootPath)) {
                continue; // 已在根目录
            }
            if (Files.isRegularFile(disabledPath)) {
                moveWithUndo(disabledPath, rootPath, undoMoves);
                for (String companion : sidecarNames(disabledDir, baseName(item.getName()))) {
                    moveWithUndo(disabledDir.resolve(companion), addonsRoot.resolve(companion), undoMoves);
                }
                result.setEnabled(result.getEnabled() + 1);
                result.getMessages().add("启用 " + item.getName());
            } else {
                result.setMissing(result.getMissing() + 1);
                result.getMessages().add("缺失 " + item.getName());
            }
        }
        disableExtraRootVpks(addonsRoot, disabledDir, manifest, undoMoves, result);
    }

    private void executeFullRestore(Path addonsRoot, Path disabledDir, Path snapshotDir, SnapshotManifest manifest,
                                    SnapshotRestorePlan plan, Path backupDir, List<Path[]> undoMoves,
                                    SnapshotRestoreResult result) throws IOException {
        Path staging = snapshotRoot().resolve(".staging-" + UUID.randomUUID());
        try {
            Files.createDirectories(staging);
            Map<String, String> expected = new HashMap<>();
            for (SnapshotManifest.Item item : manifest.getItems()) {
                expected.put(lower("addons/" + item.getName()), item.getSha256());
                for (SnapshotManifest.Sidecar sidecar : item.getSidecars()) {
                    expected.put(lower("addons/" + sidecar.getName()), sidecar.getSha256());
                }
            }
            // 解压 + 校验，全部通过后才动真实文件
            publishProgress("extracting", "正在解压并校验备份包…", 0, 0, 0, 0, null);
            extractVerified(snapshotDir.resolve("payload" + FileTypeConstants.zip()), staging, expected);

            int total = manifest.getItems().size();
            int done = 0;
            for (SnapshotManifest.Item item : manifest.getItems()) {
                done++;
                publishProgress("restoring", "正在还原 " + item.getName(), done, total, 0, 0, null);
                restoreOne(addonsRoot, disabledDir, staging, backupDir, item.getName(), item.getSha256(), undoMoves, result);
                for (SnapshotManifest.Sidecar sidecar : item.getSidecars()) {
                    restoreOne(addonsRoot, disabledDir, staging, backupDir, sidecar.getName(), sidecar.getSha256(), undoMoves, result);
                }
            }

            // 还原 addonlist.txt
            Path snapshotAddonList = snapshotDir.resolve("addonlist" + FileTypeConstants.txt());
            if (manifest.getAddonList().isExists() && Files.isRegularFile(snapshotAddonList)) {
                Path target = addonListPath(addonsRoot);
                // TODO(重构): addonlist.txt 覆盖前虽然备份了旧文件，但没有把这次覆盖登记进 undoMoves，后续步骤失败回滚时不会恢复 addonlist.txt，会留下半恢复状态；建议把 addonlist 的备份/恢复纳入同一套 undo 机制。
                if (Files.isRegularFile(target)) {
                    Path backup = backupDir.resolve("addonlist" + FileTypeConstants.txt());
                    Files.createDirectories(backupDir);
                    Files.copy(target, backup, StandardCopyOption.REPLACE_EXISTING);
                }
                Files.createDirectories(target.getParent());
                Files.copy(snapshotAddonList, target, StandardCopyOption.REPLACE_EXISTING);
                result.getMessages().add("已还原 addonlist.txt");
            }

            disableExtraRootVpks(addonsRoot, disabledDir, manifest, undoMoves, result);
        } finally {
            deleteQuietly(staging);
        }
    }

    private void restoreOne(Path addonsRoot, Path disabledDir, Path staging, Path backupDir,
                            String fileName, String expectedSha, List<Path[]> undoMoves,
                            SnapshotRestoreResult result) throws IOException {
        Path staged = staging.resolve("addons").resolve(fileName);
        if (!Files.isRegularFile(staged)) {
            return;
        }
        Path target = addonsRoot.resolve(fileName);
        if (Files.isRegularFile(target) && hashEquals(target, expectedSha)) {
            return;
        }
        if (Files.isRegularFile(target)) {
            Path backup = backupDir.resolve(ModLocationEnum.ROOT.getValue()).resolve(fileName);
            Files.createDirectories(backup.getParent());
            Files.move(target, backup, StandardCopyOption.REPLACE_EXISTING);
            undoMoves.add(new Path[]{target, backup});
        }
        Path disabledCopy = disabledDir.resolve(fileName);
        if (Files.isRegularFile(disabledCopy)) {
            // 不直接删除：先备份，便于失败回滚
            Path backup = backupDir.resolve(ModLocationEnum.DISABLED.getValue()).resolve(fileName);
            Files.createDirectories(backup.getParent());
            Files.move(disabledCopy, backup, StandardCopyOption.REPLACE_EXISTING);
            undoMoves.add(new Path[]{disabledCopy, backup});
        }
        Files.createDirectories(target.getParent());
        Files.move(staged, target, StandardCopyOption.REPLACE_EXISTING);
        result.setRestored(result.getRestored() + 1);
        result.getMessages().add("还原 " + fileName);
    }

    /** 根目录中不在快照里的 VPK 移入 disabled；重名则放进 disabled/.duplicates */
    private void disableExtraRootVpks(Path addonsRoot, Path disabledDir, SnapshotManifest manifest,
                                      List<Path[]> undoMoves, SnapshotRestoreResult result) throws IOException {
        Set<String> desired = new LinkedHashSet<>();
        for (SnapshotManifest.Item item : manifest.getItems()) {
            desired.add(item.getName().toLowerCase(Locale.ROOT));
        }
        Path duplicates = disabledDir.resolve(".duplicates");
        try (Stream<Path> files = Files.list(addonsRoot)) {
            for (Path path : files.filter(Files::isRegularFile).toList()) {
                String name = path.getFileName().toString();
                String lower = name.toLowerCase(Locale.ROOT);
                if (!lower.endsWith(FileTypeConstants.vpk()) || desired.contains(lower)) {
                    continue;
                }
                Path target = disabledDir.resolve(name);
                if (Files.exists(target)) {
                    Files.createDirectories(duplicates);
                    target = duplicates.resolve(name);
                }
                moveWithUndo(path, target, undoMoves);
                result.setDisabled(result.getDisabled() + 1);
                result.getMessages().add("禁用 " + name);
            }
        }
    }

    // ==================== 构建快照 ====================

    private SnapshotManifest buildFilenameManifest(Path addonsRoot, String id, String name) throws IOException {
        SnapshotManifest manifest = baseManifest(addonsRoot, id, name, SnapshotTypeEnum.FILENAME);
        manifest.setItems(collectItems(addonsRoot, false));
        fillAddonListInfo(addonsRoot, manifest);
        return manifest;
    }

    private SnapshotManifest buildFullManifest(Path addonsRoot, String id, String name, Path tmpDir) throws IOException {
        SnapshotManifest manifest = baseManifest(addonsRoot, id, name, SnapshotTypeEnum.FULL);
        publishProgress("collecting", "正在统计要备份的文件…", 0, 0, 0, 0, null);
        manifest.setItems(collectItems(addonsRoot, true));
        fillAddonListInfo(addonsRoot, manifest);

        // 预先汇总总字节，供进度条按实际体积推进（而不是按条目数，条目大小差异很大）
        long plannedBytes = 0;
        for (SnapshotManifest.Item item : manifest.getItems()) {
            plannedBytes += item.getSize();
            for (SnapshotManifest.Sidecar sidecar : item.getSidecars()) {
                plannedBytes += sidecar.getSize();
            }
        }
        int itemTotal = manifest.getItems().size();
        int itemDone = 0;
        long doneBytes = 0;

        Path zipTmp = tmpDir.resolve("payload" + FileTypeConstants.zip() + FileTypeConstants.tmp());
        long totalBytes = 0;
        try (OutputStream os = Files.newOutputStream(zipTmp);
             ZipOutputStream zip = new ZipOutputStream(os)) {
            if (manifest.getAddonList().isExists()) {
                byte[] raw = Files.readAllBytes(addonListPath(addonsRoot));
                putZipBytes(zip, "addonlist" + FileTypeConstants.txt(), raw);
                totalBytes += raw.length;
            }
            for (SnapshotManifest.Item item : manifest.getItems()) {
                totalBytes += writeZipFile(zip, addonsRoot.resolve(item.getName()), "addons/" + item.getName(),
                        item);
                for (SnapshotManifest.Sidecar sidecar : item.getSidecars()) {
                    totalBytes += writeZipFile(zip, addonsRoot.resolve(sidecar.getName()),
                            "addons/" + sidecar.getName(), sidecar);
                }
                itemDone++;
                doneBytes += item.getSize();
                for (SnapshotManifest.Sidecar sidecar : item.getSidecars()) {
                    doneBytes += sidecar.getSize();
                }
                // 逐个条目上报：完整备份时这是唯一耗时的循环，进度条据此平滑推进
                publishProgress("packing", "正在打包 " + item.getName(),
                        itemDone, itemTotal, doneBytes, plannedBytes, null);
            }
        }
        Files.move(zipTmp, tmpDir.resolve("payload" + FileTypeConstants.zip()), StandardCopyOption.REPLACE_EXISTING);
        manifest.setTotalBytes(totalBytes);
        return manifest;
    }

    private long writeZipFile(ZipOutputStream zip, Path source, String entryName, Object target) throws IOException {
        MessageDigest digest = sha256();
        zip.putNextEntry(new ZipEntry(entryName));
        long size;
        try (InputStream in = Files.newInputStream(source);
             DigestInputStream dis = new DigestInputStream(in, digest)) {
            size = dis.transferTo(zip);
        }
        zip.closeEntry();
        String sha = hex(digest.digest());
        if (target instanceof SnapshotManifest.Item item) {
            item.setSize(size);
            item.setSha256(sha);
        } else if (target instanceof SnapshotManifest.Sidecar sidecar) {
            sidecar.setSize(size);
            sidecar.setSha256(sha);
        }
        return size;
    }

    private void putZipBytes(ZipOutputStream zip, String name, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }

    private List<SnapshotManifest.Item> collectItems(Path addonsRoot, boolean includeSidecars) throws IOException {
        List<Path> vpkFiles;
        try (Stream<Path> files = Files.list(addonsRoot)) {
            vpkFiles = files.filter(Files::isRegularFile)
                    .filter(p -> lower(p.getFileName().toString()).endsWith(FileTypeConstants.vpk()))
                    .sorted(Comparator.comparing(p -> lower(p.getFileName().toString())))
                    .toList();
        }
        List<SnapshotManifest.Item> items = new ArrayList<>();
        for (Path vpk : vpkFiles) {
            SnapshotManifest.Item item = new SnapshotManifest.Item();
            item.setName(vpk.getFileName().toString());
            item.setSize(Files.size(vpk));
            item.setModifiedAt(Files.getLastModifiedTime(vpk).toString());
            item.setSidecars(new ArrayList<>());
            if (includeSidecars) {
                for (String companion : sidecarNames(addonsRoot, baseName(item.getName()))) {
                    Path path = addonsRoot.resolve(companion);
                    SnapshotManifest.Sidecar sidecar = new SnapshotManifest.Sidecar();
                    sidecar.setName(companion);
                    sidecar.setSize(Files.size(path));
                    item.getSidecars().add(sidecar);
                }
            }
            items.add(item);
        }
        return items;
    }

    private SnapshotManifest baseManifest(Path addonsRoot, String id, String name, SnapshotTypeEnum type) {
        SnapshotManifest manifest = new SnapshotManifest();
        manifest.setSchemaVersion(SCHEMA_VERSION);
        manifest.setId(id);
        manifest.setName(name);
        manifest.setType(type.getValue());
        manifest.setCreatedAt(LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME));
        manifest.setSourceRoot(addonsRoot.toString());
        manifest.setItems(new ArrayList<>());
        manifest.setAddonList(new SnapshotManifest.AddonList());
        return manifest;
    }

    private void fillAddonListInfo(Path addonsRoot, SnapshotManifest manifest) throws IOException {
        Path path = addonListPath(addonsRoot);
        if (!Files.isRegularFile(path)) {
            return;
        }
        byte[] raw = Files.readAllBytes(path);
        MessageDigest digest = sha256();
        digest.update(raw);
        SnapshotManifest.AddonList info = new SnapshotManifest.AddonList();
        info.setExists(true);
        info.setSize(raw.length);
        info.setSha256(hex(digest.digest()));
        manifest.setAddonList(info);
    }

    // ==================== 通用工具 ====================

    private SnapshotRestoreAction action(SnapshotRestoreActionKindEnum kind, String modName, String fileName, String detail, long size) {
        return SnapshotRestoreAction.builder()
                .kind(kind).modName(modName).fileName(fileName).detail(detail).sizeBytes(size)
                .build();
    }

    private SnapshotManifest readManifest(Path dir) {
        Path path = dir.resolve("manifest" + FileTypeConstants.json());
        try {
            SnapshotManifest manifest = objectMapper.readValue(path.toFile(), SnapshotManifest.class);
            // schemaVersion 必须落在 [1, SCHEMA_VERSION]，防止新版本写出的清单被旧代码误读
            if (manifest.getSchemaVersion() <= 0 || manifest.getSchemaVersion() > SCHEMA_VERSION) {
                throw new IllegalStateException("不支持的快照版本: " + manifest.getSchemaVersion());
            }
            if (manifest.getItems() == null) {
                manifest.setItems(new ArrayList<>());
            }
            for (SnapshotManifest.Item item : manifest.getItems()) {
                if (item.getSidecars() == null) {
                    item.setSidecars(new ArrayList<>());
                }
            }
            return manifest;
        } catch (IOException e) {
            throw new IllegalStateException("读取快照清单失败: " + e.getMessage(), e);
        }
    }

    private void writeManifest(Path dir, SnapshotManifest manifest) {
        try {
            Files.createDirectories(dir);
            byte[] data = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(manifest);
            Path tmp = dir.resolve("manifest" + FileTypeConstants.json() + FileTypeConstants.tmp());
            Files.write(tmp, data);
            Files.move(tmp, dir.resolve("manifest" + FileTypeConstants.json()), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("写入快照清单失败: " + e.getMessage(), e);
        }
    }

    private Path resolve(String id) {
        if (!isSnapshotId(id)) {
            throw new IllegalArgumentException("无效的快照 ID");
        }
        Path dir = snapshotRoot().resolve(id);
        if (!Files.isDirectory(dir)) {
            throw new IllegalArgumentException("快照不存在: " + id);
        }
        return dir;
    }

    private static boolean isSnapshotId(String id) {
        return id.startsWith("snap_") && id.equals(Paths.get(id).getFileName().toString())
                && !id.contains("..");
    }

    private static String newSnapshotId() {
        String time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        return "snap_" + time + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private static String sanitizeName(String name) {
        String cleaned = name == null ? "" : name.trim();
        cleaned = cleaned.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        cleaned = cleaned.replaceAll("\\s+", " ");
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("快照名称不能为空");
        }
        if (cleaned.codePointCount(0, cleaned.length()) > 80) {
            throw new IllegalArgumentException("快照名称不能超过 80 个字符");
        }
        return cleaned;
    }

    private static String validateName(String name) {
        if (name == null || name.isBlank()) {
            return "快照中存在空文件名";
        }
        if (name.contains("/") || name.contains("\\") || name.contains("..")) {
            return "快照中存在非法文件名: " + name;
        }
        return null;
    }

    private static Path addonListPath(Path addonsRoot) {
        Path parent = addonsRoot.getParent();
        return (parent == null ? addonsRoot : parent).resolve("addonlist" + FileTypeConstants.txt());
    }

    private static String baseName(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? fileName : fileName.substring(0, dot);
    }

    private static List<String> sidecarNames(Path dir, String base) {
        List<String> result = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return result;
        }
        String lowerBase = lower(base);
        try (Stream<Path> files = Files.list(dir)) {
            List<String> all = files.filter(Files::isRegularFile)
                    .map(p -> p.getFileName().toString())
                    .toList();
            for (String ext : SIDECAR_EXTENSIONS) {
                for (String name : all) {
                    if (lower(name).equals(lowerBase + ext)) {
                        result.add(name);
                    }
                }
            }
        } catch (IOException ignored) {
            // 目录不可读时视为没有伴随文件
        }
        return result;
    }

    private static Map<String, Path> indexDirectory(Path dir) {
        Map<String, Path> index = new java.util.LinkedHashMap<>();
        if (!Files.isDirectory(dir)) {
            return index;
        }
        try (Stream<Path> files = Files.list(dir)) {
            files.filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(p -> lower(p.getFileName().toString())))
                    .forEach(p -> index.putIfAbsent(lower(p.getFileName().toString()), p));
        } catch (IOException e) {
            throw new IllegalStateException("读取目录失败: " + dir, e);
        }
        return index;
    }

    private static Set<String> zipEntryNames(Path zipPath) {
        Set<String> names = new LinkedHashSet<>();
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(zipPath))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                names.add(entry.getName());
            }
        } catch (IOException e) {
            throw new IllegalStateException("读取备份包失败: " + e.getMessage(), e);
        }
        return names;
    }

    /** 解压所需条目并逐个校验 SHA-256，任何不匹配都会抛错（此时尚未改动真实文件） */
    private void extractVerified(Path zipPath, Path staging, Map<String, String> expectedShaByEntry) throws IOException {
        Set<String> expectedEntries = new LinkedHashSet<>();
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(zipPath))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String entryName = entry.getName();
                String expectedSha = expectedShaByEntry.get(lower(entryName));
                if (expectedSha == null) {
                    continue;
                }
                Path target = staging.resolve(entryName);
                Files.createDirectories(target.getParent());
                MessageDigest digest = sha256();
                // 注意：不能关闭 DigestInputStream，否则会连带关闭外层的 ZipInputStream
                try (OutputStream out = Files.newOutputStream(target)) {
                    DigestInputStream dis = new DigestInputStream(zip, digest);
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = dis.read(buffer)) > 0) {
                        out.write(buffer, 0, read);
                    }
                }
                String actual = hex(digest.digest());
                if (!actual.equalsIgnoreCase(expectedSha)) {
                    throw new IOException("备份文件校验失败: " + entryName);
                }
                expectedEntries.add(lower(entryName));
            }
        }
        for (String needed : expectedShaByEntry.keySet()) {
            if (!expectedEntries.contains(needed)) {
                throw new IOException("备份包缺少文件: " + needed);
            }
        }
    }

    private static void moveWithUndo(Path source, Path target, List<Path[]> undoMoves) throws IOException {
        Files.createDirectories(target.getParent());
        Files.move(source, target);
        undoMoves.add(new Path[]{source, target});
    }

    private static boolean hashEquals(Path file, String expected) {
        if (expected == null || expected.isBlank()) {
            return false;
        }
        try (InputStream in = Files.newInputStream(file);
             DigestInputStream dis = new DigestInputStream(in, sha256())) {
            dis.transferTo(OutputStream.nullOutputStream());
            return hex(dis.getMessageDigest().digest()).equalsIgnoreCase(expected);
        } catch (IOException e) {
            return false;
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static long sizeOf(Path path) {
        try {
            return Files.isRegularFile(path) ? Files.size(path) : 0;
        } catch (IOException e) {
            return 0;
        }
    }

    private static long directorySize(Path dir) {
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        try (Stream<Path> files = Files.walk(dir)) {
            return files.filter(Files::isRegularFile).mapToLong(SnapshotService::sizeOf).sum();
        } catch (IOException e) {
            return 0;
        }
    }

    private static void deleteDirectory(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> files = Files.walk(dir)) {
            files.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // 清理尽力而为
                }
            });
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            deleteDirectory(path);
        } catch (IOException ignored) {
            // 清理尽力而为
        }
    }

    private static String lower(String value) {
        return value.toLowerCase(Locale.ROOT);
    }
}
