package net.kick.bis.domain.mod.service;

/*
 * 文件职责：扫描 addons 目录列出 Mod、切换启用/禁用、批量操作；启停通过移动文件实现。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：VpkParser（解析 VPK 标签/元数据）、IModMetaRepository（SQLite mod_meta 解析结果缓存）、
 *           IModIdentityRepository（mod_identity 文件身份表，用于识别外部改名）、
 *           ITagIndexStore（重命名时同步标签键）、IModLoadOrderService（重命名时同步 addonlist 条目）、
 *           ModEntity（领域实体）、ModMeta（解析结果值对象）。
 * 被谁调用：trigger 模块 ModController、domain.problemScan.service.ProblemScanService、domain.mod.service.ModelStatsService。
 * 数据来源/去向：addons 目录（root / disabled / workshop 三处）是启停状态的唯一真相；
 *               VPK 解析结果缓存在 mod_meta 表，文件身份记录在 mod_identity 表。
 * 结构说明：文件系统仍是 Mod 的仓储，mod_meta 只是解析结果缓存，不参与启停判定；
 *           mod_identity 用于在文件名被外部修改后认回同一个 Mod 并迁移标签。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.mod.adapter.repository.IModIdentityRepository;
import net.kick.bis.domain.mod.adapter.repository.IModMetaRepository;
import net.kick.bis.domain.mod.model.entity.ModEntity;
import net.kick.bis.domain.mod.model.valobj.BatchOpResult;
import net.kick.bis.domain.mod.model.valobj.ModIdentity;
import net.kick.bis.domain.mod.model.valobj.ModLoadOrder;
import net.kick.bis.domain.mod.model.valobj.ModMeta;
import net.kick.bis.domain.mod.model.valobj.ModMetaCache;
import net.kick.bis.domain.mod.model.valobj.ModMoveResult;
import net.kick.bis.domain.mod.model.valobj.ModRenameNotice;
import net.kick.bis.domain.tagIndexStore.service.ITagIndexStore;
import net.kick.bis.domain.vpk.model.valobj.VpkSummary;
import net.kick.bis.domain.vpk.service.support.VpkParser;
import net.kick.bis.domain.workshop.model.valobj.WorkshopMeta;
import net.kick.bis.domain.workshop.service.IWorkshopMetaService;
import net.kick.bis.types.common.FileTypeConstants;
import net.kick.bis.types.enums.BatchOpStatusEnum;
import net.kick.bis.types.enums.DownloadSourceEnum;
import net.kick.bis.types.enums.ModLocationEnum;
import net.kick.bis.types.enums.ModSortEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Mod 管理服务：扫描 addons 目录 + 启用/禁用切换 + 批量操作
 *
 * 约定：禁用就是把 VPK 移入 addons/disabled/ 子目录，启用移回根目录。
 * L4D2 只加载 addons 根目录下的 .vpk，所以移动即生效，无需任何配置文件。
 * 重命名会同步迁移标签索引与 addonlist.txt 条目；删除会清理标签、缓存与 addonlist 条目；创意工坊文件禁止重命名。
 * 自定义标签由 tagIndexStore（SQLite mod_tag / mod_tag_secondary）维护。
 *
 * <p>身份识别：扫描时用文件系统身份（fileKey 或「大小+创建时间+修改时间」）比对历史记录，
 * 发现文件名被外部修改时自动迁移标签、隐藏状态与解析缓存，并通过 ModRenameNotifier 提示前端。
 *
 * <p>职责边界：目录扫描与文件搬运属于本服务；解析细节委托 VpkParser，
 * 解析结果以 {@link ModMeta} 值对象整体挂到 {@link ModEntity} 上。
 * <p>生命周期：Spring 单例（@Service），依赖由容器注入。
 * <p>线程安全：无实例字段，但并发 toggle 同名文件存在 check-then-move 竞争；批量操作内部串行。
 * <p>可变状态：无。
 */
@Slf4j
@Service
public class ModManageService implements IModManageService {

    @Autowired
    private IModMetaRepository modMetaRepository;

    @Autowired
    private IModIdentityRepository modIdentityRepository;

    @Autowired
    private ModRenameNotifier modRenameNotifier;

    @Autowired
    private ITagIndexStore tagIndexStore;

    @Autowired
    private IModLoadOrderService modLoadOrderService;

    @Autowired
    private IWorkshopMetaService workshopMetaService;

    // TODO(重构): 启停规则（root/disabled/workshop 语义）与文件系统操作（Files.move、伴随文件搬运）耦合在本类，
    // 建议抽出 ModFileStorage 端口，让领域规则与磁盘布局解耦，同时便于替换实现与单元测试。

    /** 伴随文件扩展名（与 VPK 同名的预览图与元数据文件） */
    private static final String[] SIDECAR_EXTENSIONS = {
            FileTypeConstants.jpg(),
            FileTypeConstants.jpeg(),
            FileTypeConstants.png(),
            FileTypeConstants.gif(),
            FileTypeConstants.meta()
    };

    /**
     * 扫描 addons 下三个位置：
     * 根目录 = 启用，disabled/ = 禁用，workshop/ = 创意工坊（游戏加载，但需先转移才能启停）
     *
     * <p>扫描时会用文件系统身份比对历史记录，识别外部改名并自动迁移标签与隐藏状态。
     *
     * @param addonDir addons 目录绝对路径
     * @return 按文件名（不区分大小写）排序的 Mod 列表
     * @throws IllegalArgumentException addons 目录不存在
     * @throws java.io.UncheckedIOException 目录无法读取
     * 副作用：缓存未命中时打开 VPK 解析（只读）；解析结果写入 mod_meta；身份记录写入 mod_identity。
     */
    @Override
    public List<ModEntity> listMods(String addonDir) {
        return listMods(addonDir, ModSortEnum.FILE_NAME, true);
    }

    @Override
    public List<ModEntity> listMods(String addonDir, ModSortEnum sort, boolean ascending) {
        Path root = Paths.get(addonDir);
        if (!Files.isDirectory(root)) {
            throw new IllegalArgumentException("addons 目录无效：" + addonDir);
        }
        List<ModEntity> raw = new ArrayList<>();
        collect(root, root, ModLocationEnum.ROOT, raw);
        Path disabledDir = root.resolve(ModLocationEnum.DISABLED.getValue());
        if (Files.isDirectory(disabledDir)) {
            collect(root, disabledDir, ModLocationEnum.DISABLED, raw);
        }
        Path workshopDir = root.resolve(ModLocationEnum.WORKSHOP.getValue());
        if (Files.isDirectory(workshopDir)) {
            collect(root, workshopDir, ModLocationEnum.WORKSHOP, raw);
        }
        // 先按文件身份对齐历史记录，处理「外部改名」导致的标签丢失
        syncIdentities(raw);
        List<ModEntity> result = fillMetaFromCache(raw);
        attachWorkshopMeta(result);
        cleanupStaleMeta(result);
        sortMods(addonDir, result, sort, ascending);
        return result;
    }

    /**
     * 按请求的列表顺序排序。
     *
     * <p>加载顺序需要读取 addonlist.txt；读取失败时退回按文件名排序，不影响列表接口。
     * 反向只作用于排序主键，未列入 addonlist 的 Mod 始终排在最后。
     *
     * @param addonDir  addons 根目录
     * @param mods      待排序列表（原地排序）
     * @param sort      排序字段；null 时按文件名
     * @param ascending true 正序 / false 倒序
     * 副作用：加载顺序排序时只读 addonlist.txt
     */
    private void sortMods(String addonDir, List<ModEntity> mods, ModSortEnum sort, boolean ascending) {
        ModSortEnum field = sort == null ? ModSortEnum.FILE_NAME : sort;
        int dir = ascending ? 1 : -1;
        Comparator<ModEntity> byName = (a, b) ->
                dir * a.getFileName().compareToIgnoreCase(b.getFileName());
        if (field == ModSortEnum.UPDATED) {
            mods.sort((a, b) -> {
                int cmp = dir * Long.compare(a.getLastModified(), b.getLastModified());
                return cmp != 0 ? cmp : byName.compare(a, b);
            });
            return;
        }
        if (field == ModSortEnum.TITLE) {
            mods.sort((a, b) -> {
                int cmp = dir * compareNullable(a.getDisplayTitle(), b.getDisplayTitle());
                return cmp != 0 ? cmp : byName.compare(a, b);
            });
            return;
        }
        if (field == ModSortEnum.LOAD_ORDER) {
            Map<String, Integer> order = loadOrderIndexOf(addonDir);
            mods.sort((a, b) -> {
                Integer ai = order.get(a.getFileName().toLowerCase(Locale.ROOT));
                Integer bi = order.get(b.getFileName().toLowerCase(Locale.ROOT));
                if (ai == null && bi == null) {
                    return byName.compare(a, b);
                }
                if (ai == null) {
                    return 1;
                }
                if (bi == null) {
                    return -1;
                }
                int cmp = dir * Integer.compare(ai, bi);
                return cmp != 0 ? cmp : byName.compare(a, b);
            });
            return;
        }
        mods.sort(byName);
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

    /**
     * 读取 addonlist.txt 的文件名顺序。
     *
     * @param addonDir addons 根目录
     * @return 小写文件名 → 下标；文件不存在或读取失败时返回空表
     * 副作用：只读 addonlist.txt
     */
    private Map<String, Integer> loadOrderIndexOf(String addonDir) {
        Map<String, Integer> index = new HashMap<>();
        try {
            ModLoadOrder order = modLoadOrderService.read(addonDir);
            if (order.getNames() == null) {
                return index;
            }
            for (int i = 0; i < order.getNames().size(); i++) {
                String name = order.getNames().get(i);
                if (name != null && !name.isBlank()) {
                    index.putIfAbsent(name.toLowerCase(Locale.ROOT), i);
                }
            }
        } catch (Exception e) {
            log.warn("读取 addonlist 顺序失败，加载顺序排序回退为文件名", e);
        }
        return index;
    }

    /**
     * 用 mod_meta 缓存补全解析字段；未命中或文件已变化时才真正解析 VPK。
     *
     * <p>缓存命中但库中路径与磁盘不一致时（启停移动过文件），只刷新路径列，不重新解析。
     */
    private List<ModEntity> fillMetaFromCache(List<ModEntity> raw) {
        if (raw.isEmpty()) {
            return new ArrayList<>();
        }
        List<String> keys = new ArrayList<>(raw.size());
        for (ModEntity entity : raw) {
            keys.add(entity.getCacheKey());
        }
        Map<String, ModMetaCache> cached = new HashMap<>();
        try {
            for (ModMetaCache entry : modMetaRepository.findMeta(keys)) {
                cached.put(entry.getCacheKey(), entry);
            }
        } catch (Exception e) {
            // 缓存不可用不影响列表：退化为逐个解析
            log.warn("读取 Mod 元数据缓存失败，回退为直接解析", e);
            cached.clear();
        }

        List<ModEntity> result = new ArrayList<>(raw.size());
        for (ModEntity entity : raw) {
            ModMetaCache entry = cached.get(entity.getCacheKey());
            if (entry != null && entity.isMetaReusable(entry.getMeta())) {
                entity.attachMeta(entry.getMeta());
                refreshCachedPath(entity, entry);
            } else {
                parseAndAttach(entity);
            }
            result.add(entity);
        }
        return result;
    }

    /**
     * 挂载工坊 .meta：只读取与 VPK 同名的伴随文件，不发起任何网络请求。
     *
     * <p>信息存储关闭时不覆盖 VPK 的标题/作者/描述，也不计算更新标记；
     * 已存在的 .meta 不会删除，重新开启后下一轮扫描即可恢复展示。
     */
    private void attachWorkshopMeta(List<ModEntity> mods) {
        if (mods.isEmpty()) {
            return;
        }
        boolean displayEnabled = workshopMetaService.isMetaEnabled();
        boolean updateCheckEnabled = displayEnabled && workshopMetaService.isUpdateCheckEnabled();
        for (ModEntity mod : mods) {
            try {
                WorkshopMeta meta = workshopMetaService.read(Paths.get(mod.getFilePath()));
                if (meta == null) {
                    continue;
                }
                if (!displayEnabled) {
                    // 信息存储关闭：不覆盖标题/作者/描述，但工坊 ID 仍用于链接与识别
                    mod.attachWorkshopIdentity(meta);
                    continue;
                }
                boolean hasUpdate = updateCheckEnabled && workshopMetaService.isUpdateAvailable(meta);
                mod.attachWorkshopMeta(meta, hasUpdate);
            } catch (Exception e) {
                log.debug("读取工坊 .meta 失败: {}", mod.getFilePath(), e);
            }
        }
    }

    /**
     * 缓存命中时同时对齐数据库里的路径与禁用状态。
     *
     * <p>磁盘扫描结果始终优先：用户在资源管理器里挪动文件后，下次列表就会把库里的状态纠正回来。
     * 刷新失败不影响列表返回。
     */
    private void refreshCachedPath(ModEntity entity, ModMetaCache entry) {
        boolean disabled = !entity.isEnabled();
        if (Objects.equals(entry.getFilePath(), entity.getFilePath()) && entry.isDisabled() == disabled) {
            return;
        }
        try {
            modMetaRepository.updateMetaState(entity.getFileName(), entity.getFilePath(), disabled);
        } catch (Exception e) {
            log.warn("刷新 Mod 文件路径缓存失败: {}", entity.getFileName(), e);
        }
    }

    /** 解析 VPK 并挂到实体上；解析失败也缓存（fileCount=-1），避免每次请求都重复尝试损坏文件 */
    private void parseAndAttach(ModEntity entity) {
        ModMeta meta;
        try {
            VpkSummary summary = VpkParser.parse(Paths.get(entity.getFilePath()));
            meta = ModMeta.fromSummary(summary, entity.getFileSize(), entity.getLastModified());
        } catch (Exception e) {
            log.warn("VPK 解析失败: {}", entity.getFilePath(), e);
            entity.attachMeta(ModMeta.parseFailed(entity.getFileSize(), entity.getLastModified(), e.getMessage()));
            upsertSafely(entity);
            return;
        }
        entity.attachMeta(meta);
        upsertSafely(entity);
    }

    private void upsertSafely(ModEntity entity) {
        try {
            modMetaRepository.upsertMeta(entity);
        } catch (Exception e) {
            log.warn("写入 Mod 元数据缓存失败: {}", entity.getFileName(), e);
        }
    }

    /** 清理已不存在文件的缓存行，避免长期运行后残留 */
    private void cleanupStaleMeta(List<ModEntity> current) {
        try {
            List<String> keep = new ArrayList<>(current.size());
            for (ModEntity entity : current) {
                keep.add(entity.getFileName());
            }
            modMetaRepository.deleteMetaExcept(keep);
        } catch (Exception e) {
            log.warn("清理 Mod 元数据缓存失败", e);
        }
    }

    /**
     * 切换启用状态：根目录 <-> disabled；workshop 文件必须先转移，不允许直接启停。
     *
     * @param addonDir addons 目录绝对路径
     * @param fileName 文件名（仅 base name，必须 .vpk 结尾）
     * @return 切换后位置对应的 Mod 实体
     * @throws IllegalArgumentException 目录无效或文件名非法（含路径分隔符/非 .vpk）
     * @throws IllegalStateException 创意工坊文件、或目标位置已有同名文件
     * @throws IOException 文件不存在或移动失败
     * 副作用：移动 VPK 文件及其同名伴随文件（预览图/.meta），移动是原子的（ATOMIC_MOVE）。
     */
    @Override
    public ModEntity toggle(String addonDir, String fileName) throws IOException {
        Path root = Paths.get(addonDir);
        if (!Files.isDirectory(root)) {
            throw new IllegalArgumentException("addons 目录无效：" + addonDir);
        }
        // 防路径穿越：文件名不允许带路径分隔符，只允许操作真实的 .vpk 文件
        if (fileName.contains("\\") || fileName.contains("/")
                || !fileName.toLowerCase(Locale.ROOT).endsWith(FileTypeConstants.vpk())) {
            throw new IllegalArgumentException("非法文件名：" + fileName);
        }

        Path source = findSource(root, fileName);
        Path workshopDir = root.resolve(ModLocationEnum.WORKSHOP.getValue());
        if (source.getParent().equals(workshopDir)) {
            throw new IllegalStateException("创意工坊文件需先转移到 addons 根目录才能启停（转移功能稍后提供）");
        }
        boolean enabling = source.getParent().equals(root.resolve(ModLocationEnum.DISABLED.getValue()));
        Path targetDir = enabling ? root : root.resolve(ModLocationEnum.DISABLED.getValue());
        Path target = targetDir.resolve(fileName);

        if (Files.exists(target)) {
            throw new IllegalStateException("目标位置已存在同名文件：" + fileName);
        }
        Files.createDirectories(targetDir);
        // 先移动 VPK 再移动伴随文件：伴随文件失败只记警告（见 moveSidecar）
        Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        moveSidecar(source, target);
        log.info("Mod 状态切换: {} -> {}（{}）", source, target, enabling ? "启用" : "禁用");

        ModEntity entity = toEntity(root, target, enabling ? ModLocationEnum.ROOT : ModLocationEnum.DISABLED);
        // 移动不改内容，缓存仍然有效；直接用缓存补全解析字段，未命中时才解析
        fillMetaFromCache(List.of(entity));
        return entity;
    }

    /**
     * 将 workshop 下的 VPK 转移到 addons 根目录（转移即启用）。
     *
     * <p>只接受 workshop 目录中的文件；根目录已有同名 VPK 时拒绝，避免覆盖。
     * 预览图与 .meta 等伴随文件跟着移动；移动失败只记日志，不回滚 VPK。
     */
    @Override
    public ModEntity transferFromWorkshop(String addonDir, String fileName) throws IOException {
        Path root = Paths.get(addonDir);
        if (!Files.isDirectory(root)) {
            throw new IllegalArgumentException("addons 目录无效：" + addonDir);
        }
        if (fileName.contains("\\") || fileName.contains("/")
                || !fileName.toLowerCase(Locale.ROOT).endsWith(FileTypeConstants.vpk())) {
            throw new IllegalArgumentException("无法识别的文件名：" + fileName);
        }

        Path workshopDir = root.resolve(ModLocationEnum.WORKSHOP.getValue());
        Path source = workshopDir.resolve(fileName);
        if (!Files.isRegularFile(source)) {
            throw new IllegalStateException("只能转移 workshop 目录中的文件：" + fileName);
        }
        Path target = root.resolve(fileName);
        if (Files.exists(target)) {
            throw new IllegalStateException("目标位置已存在同名文件：" + fileName);
        }

        Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        moveSidecar(source, target);
        log.info("Mod 已从创意工坊转移: {} -> {}", source, target);

        ModEntity entity = toEntity(root, target, ModLocationEnum.ROOT);
        // 内容未变，缓存仍有效；fillMetaFromCache 会顺带把 mod_meta 里的路径刷到新位置
        fillMetaFromCache(List.of(entity));
        // 原项目在「工坊转移到根目录」时也会补写 .meta；工坊文件名即作品 ID
        String workshopId = workshopIdFromFileName(fileName);
        if (workshopId != null) {
            workshopMetaService.saveFromDownloadAsync(DownloadSourceEnum.WORKSHOP, workshopId,
                    entity.getTitle(), null, target);
        }
        return entity;
    }

    /** 工坊文件名即作品 ID（<id>.vpk）；不是纯数字时返回 null */
    private static String workshopIdFromFileName(String fileName) {
        int dot = fileName.lastIndexOf('.');
        String id = dot > 0 ? fileName.substring(0, dot) : fileName;
        if (id.isEmpty() || id.length() > 20) {
            return null;
        }
        for (int i = 0; i < id.length(); i++) {
            if (!Character.isDigit(id.charAt(i))) {
                return null;
            }
        }
        return id;
    }

    /**
     * 重命名 VPK：保持所在目录不变，同步移动伴随文件、迁移标签索引与 addonlist 条目。
     *
     * <p>workshop 文件名包含工坊 ID，改名会破坏识别，因此直接拒绝。
     * 改名后同步刷新身份记录与解析缓存键，避免下一次扫描把它误判为「外部改名」。
     */
    @Override
    public ModEntity rename(String addonDir, String fileName, String newFileName) throws IOException {
        Path root = Paths.get(addonDir);
        if (!Files.isDirectory(root)) {
            throw new IllegalArgumentException("addons 目录无效：" + addonDir);
        }
        if (fileName == null || fileName.contains("\\") || fileName.contains("/")
                || !fileName.toLowerCase(Locale.ROOT).endsWith(FileTypeConstants.vpk())) {
            throw new IllegalArgumentException("非法文件名：" + fileName);
        }

        String newName = newFileName == null ? "" : newFileName.trim();
        if (newName.isEmpty() || newName.contains("\\") || newName.contains("/")
                || !newName.toLowerCase(Locale.ROOT).endsWith(FileTypeConstants.vpk())) {
            throw new IllegalArgumentException("新文件名必须是 .vpk 文件名：" + newFileName);
        }
        if (newName.equalsIgnoreCase(fileName)) {
            throw new IllegalArgumentException("新文件名与原文件名相同");
        }

        Path source = findSource(root, fileName);
        Path workshopDir = root.resolve(ModLocationEnum.WORKSHOP.getValue());
        if (source.getParent().equals(workshopDir)) {
            throw new IllegalStateException("创意工坊文件不允许重命名：会破坏工坊 ID");
        }
        Path target = source.resolveSibling(newName);
        if (Files.exists(target)) {
            throw new IllegalStateException("目标位置已存在同名文件：" + newName);
        }
        ModLocationEnum location = source.getParent().equals(root.resolve(ModLocationEnum.DISABLED.getValue()))
                ? ModLocationEnum.DISABLED
                : ModLocationEnum.ROOT;

        Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        moveSidecar(source, target);
        tagIndexStore.rename(fileName, newName);
        modLoadOrderService.renameEntry(addonDir, fileName, newName);
        log.info("Mod 重命名: {} -> {}", source, target);

        ModEntity entity = toEntity(root, target, location);
        // 身份记录同步到新名字：否则下次扫描会把它当成「外部改名」重复提示
        try {
            modIdentityRepository.upsert(entity.toIdentity());
        } catch (Exception e) {
            log.warn("重命名后同步身份记录失败: {} -> {}", fileName, newName, e);
        }
        // 解析缓存换键，避免旧文件名的行成为孤儿
        try {
            modMetaRepository.renameMeta(fileName, newName);
        } catch (Exception e) {
            log.warn("重命名后迁移解析缓存失败: {} -> {}", fileName, newName, e);
        }
        // 文件内容未变，缓存仍可复用；新文件名首次未命中时会重新解析
        fillMetaFromCache(List.of(entity));
        attachWorkshopMeta(List.of(entity));
        return entity;
    }

    /**
     * 移动同名伴随文件（.jpg/.jpeg/.png/.gif/.meta）。
     * 这些是 VPK 外面的预览图和元数据，改名/启停时必须跟着走，否则预览会丢失
     */
    private void moveSidecar(Path source, Path target) {
        String srcName = source.getFileName().toString();
        String dstName = target.getFileName().toString();
        String srcBase = srcName.toLowerCase(Locale.ROOT).endsWith(FileTypeConstants.vpk())
                ? srcName.substring(0, srcName.length() - FileTypeConstants.vpk().length()) : srcName;
        String dstBase = dstName.toLowerCase(Locale.ROOT).endsWith(FileTypeConstants.vpk())
                ? dstName.substring(0, dstName.length() - FileTypeConstants.vpk().length()) : dstName;
        for (String ext : SIDECAR_EXTENSIONS) {
            Path from = source.resolveSibling(srcBase + ext);
            if (!Files.isRegularFile(from)) {
                continue;
            }
            try {
                Files.move(from, target.resolveSibling(dstBase + ext), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                log.warn("伴随文件移动失败: {}", from, e);
            }
        }
    }

    /** 在 addons 三个位置查找文件：根目录 → disabled → workshop */
    private Path findSource(Path root, String fileName) throws IOException {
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

    /** 扫描单个目录下的 .vpk（不递归），按位置标记 */
    private void collect(Path root, Path dir, ModLocationEnum location, List<ModEntity> out) {
        try (Stream<Path> stream = Files.list(dir)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(FileTypeConstants.vpk()))
                    .map(p -> toEntity(root, p, location))
                    .forEach(out::add);
        } catch (IOException e) {
            throw new UncheckedIOException("扫描目录失败：" + dir, e);
        }
    }

    /**
     * 从磁盘文件构建实体：身份取文件名，状态取所在位置。
     *
     * <p>文件属性（大小/修改时间/创建时间）作为缓存指纹与身份兜底，解析前先探测；
     * 探测失败时保持 0，缓存判定因指纹不符而强制重新解析。
     */
    private ModEntity toEntity(Path root, Path file, ModLocationEnum location) {
        ModEntity entity = new ModEntity(file.getFileName().toString(),
                file.toAbsolutePath().toString(), location);
        try {
            BasicFileAttributes attrs = Files.readAttributes(file, BasicFileAttributes.class);
            entity.updateFileStats(attrs.size(), attrs.lastModifiedTime().toMillis());
            entity.updateCreationTime(attrs.creationTime().toMillis());
        } catch (IOException e) {
            // 文件在扫描瞬间被删除：保留实体，属性为 0
            log.debug("读取 Mod 文件属性失败: {}", file, e);
        }
        entity.updateFileKey(readFileKey(file));
        return entity;
    }

    /**
     * 读取文件系统身份（fileKey）。
     *
     * <p>NTFS 上等价于「卷序列号 + 文件索引」，重命名与同卷移动都不会改变；
     * Windows 的 JDK 目前恒返回 null，此时调用方退回「大小 + 创建时间 + 修改时间」匹配。
     *
     * @param file 文件路径
     * @return fileKey 字符串；不支持或读取失败时返回 null
     */
    private String readFileKey(Path file) {
        try {
            Object key = Files.readAttributes(file, BasicFileAttributes.class).fileKey();
            if (key == null) {
                return null;
            }
            String text = key.toString();
            return text.isBlank() ? null : text;
        } catch (IOException e) {
            log.debug("读取文件身份失败: {}", file, e);
            return null;
        }
    }

    // ==================== 文件身份与外部改名 ====================

    /**
     * 对齐文件身份：识别「身份不变但文件名变了」的外部改名，并把标签、隐藏状态迁到新名字。
     *
     * <p>为什么需要：标签与隐藏状态按文件名存储，用户在资源管理器里改名后，
     * 若不做迁移就会变成「新文件没有标签、旧标签成为孤儿」。
     *
     * <p>匹配顺序：
     * <ol>
     *   <li>文件名未变 → 不是改名，只刷新身份记录</li>
     *   <li>identityKey 在「扫描侧」与「历史记录侧」都唯一时精确匹配</li>
     *   <li>内容指纹「大小 + 修改时间」在两侧都唯一时兜底匹配</li>
     * </ol>
     *
     * <p>唯一性是硬性条件：分段音频包这类文件可能大小、创建时间、修改时间完全相同，
     * 身份键会重复。此时无法判断谁改成了谁，只刷新记录、不迁移标签，宁可不动也不误迁移。
     *
     * <p>不做「同目录兜底」：内容被修改后文件名也变了时，磁盘上无法区分
     * 「改名并修改」与「删除旧文件 + 放入新文件」；此时按新 Mod 处理。
     *
     * <p>本应用内的重命名（rename 接口）会同步刷新身份记录，因此不会被误判为外部改名。
     *
     * @param scanned 本次扫描到的全部实体
     * 副作用：迁移 mod_tag 与 mod_meta 的键、写入 mod_identity、向通知器追加改名提示
     */
    private void syncIdentities(List<ModEntity> scanned) {
        if (scanned.isEmpty()) {
            return;
        }
        List<ModIdentity> stored;
        try {
            stored = modIdentityRepository.findAll();
        } catch (Exception e) {
            log.warn("读取 Mod 身份记录失败，跳过改名检测", e);
            return;
        }

        // 历史记录：按身份键/指纹分组，组内多于一条说明该键不唯一，不能用来判定改名
        Map<String, List<ModIdentity>> storedByKey = groupBy(stored, ModIdentity::getIdentityKey);
        Map<String, List<ModIdentity>> storedByFingerprint = groupBy(stored, ModIdentity::fingerprint);
        // 历史记录里出现过的文件名，用于判断「这是不是一个全新的文件」
        Set<String> storedNames = new HashSet<>();
        for (ModIdentity item : stored) {
            storedNames.add(item.fileNameKey());
        }

        // 本次扫描侧同样统计，两侧都唯一才允许匹配
        List<ModIdentity> currents = new ArrayList<>(scanned.size());
        for (ModEntity entity : scanned) {
            currents.add(entity.toIdentity());
        }
        Map<String, List<ModIdentity>> scannedByKey = groupBy(currents, ModIdentity::getIdentityKey);
        Map<String, List<ModIdentity>> scannedByFingerprint = groupBy(currents, ModIdentity::fingerprint);

        Set<String> scannedNames = new HashSet<>();
        Set<String> scannedPaths = new HashSet<>();
        for (ModIdentity current : currents) {
            scannedNames.add(current.fileNameKey());
            scannedPaths.add(current.getFilePath());
        }
        for (ModIdentity current : currents) {
            // 文件名没变（且历史里也有）说明不是改名，不参与匹配
            if (storedNames.contains(current.fileNameKey())) {
                upsertIdentity(current);
                continue;
            }
            ModIdentity previous = uniqueMatch(scannedByKey.get(current.getIdentityKey()),
                    storedByKey.get(current.getIdentityKey()));
            if (previous == null) {
                previous = uniqueMatch(scannedByFingerprint.get(current.fingerprint()),
                        storedByFingerprint.get(current.fingerprint()));
            }
            // 命中的旧文件名若这次仍在磁盘上，说明是「另一个同名文件」，不能算改名
            if (previous != null && !scannedNames.contains(previous.fileNameKey())
                    && !previous.getFileName().equalsIgnoreCase(current.getFileName())) {
                migrateRenamedMod(previous.getFileName(), current.getFileName());
            }
            upsertIdentity(current);
        }

        // 清理已不存在的身份记录；目录暂时不可读时 keep 为空，deleteExcept 会直接跳过
        try {
            modIdentityRepository.deleteExcept(scannedPaths);
        } catch (Exception e) {
            log.warn("清理 Mod 身份记录失败", e);
        }
    }

    /**
     * 按指定键分组。
     *
     * @param items 待分组记录
     * @param keyFn 取键函数
     * @return 键 → 记录列表
     */
    private Map<String, List<ModIdentity>> groupBy(List<ModIdentity> items,
                                                   java.util.function.Function<ModIdentity, String> keyFn) {
        Map<String, List<ModIdentity>> grouped = new HashMap<>();
        for (ModIdentity item : items) {
            grouped.computeIfAbsent(keyFn.apply(item), k -> new ArrayList<>()).add(item);
        }
        return grouped;
    }

    /**
     * 仅在「扫描侧与历史侧都恰好一条」时返回可匹配的历史记录。
     *
     * @param scannedGroup 扫描侧同键记录
     * @param storedGroup  历史侧同键记录
     * @return 唯一的历史记录；任一侧为空或数量不为 1 时返回 null（键不唯一，放弃匹配）
     */
    private ModIdentity uniqueMatch(List<ModIdentity> scannedGroup, List<ModIdentity> storedGroup) {
        if (scannedGroup == null || storedGroup == null) {
            return null;
        }
        if (scannedGroup.size() != 1 || storedGroup.size() != 1) {
            return null;
        }
        return storedGroup.get(0);
    }

    /** 写入一条身份记录，失败只记日志：身份表损坏不应影响列表返回 */
    private void upsertIdentity(ModIdentity identity) {
        try {
            modIdentityRepository.upsert(identity);
        } catch (Exception e) {
            log.warn("写入 Mod 身份记录失败: {}", identity.getFileName(), e);
        }
    }

    /**
     * 外部改名后的数据迁移：标签、隐藏状态、解析缓存与 addonlist 条目跟到新文件名。
     *
     * @param oldFileName 更改前的文件名
     * @param newFileName 更改后的文件名
     */
    private void migrateRenamedMod(String oldFileName, String newFileName) {
        boolean migrated = false;
        try {
            tagIndexStore.rename(oldFileName, newFileName);
            migrated = true;
        } catch (Exception e) {
            log.warn("迁移改名 Mod 的标签失败: {} -> {}", oldFileName, newFileName, e);
        }
        // 解析结果与文件内容无关，换主键即可继续复用，避免改名后重新打开 VPK
        try {
            modMetaRepository.renameMeta(oldFileName, newFileName);
        } catch (Exception e) {
            log.warn("迁移改名 Mod 的解析缓存失败: {} -> {}", oldFileName, newFileName, e);
        }
        if (migrated) {
            log.info("检测到 Mod 已被外部改名: {} -> {}（标签、隐藏状态与解析缓存已迁移）",
                    oldFileName, newFileName);
        } else {
            log.info("检测到 Mod 已被外部改名: {} -> {}", oldFileName, newFileName);
        }
        modRenameNotifier.add(new ModRenameNotice(oldFileName, newFileName, migrated));
    }

    // ==================== 批量操作 ====================

    /**
     * 批量启用/禁用：逐个切换，单个失败不影响其余，逐项返回结果
     * workshop 文件在 toggle 内会被拒绝并返回失败原因
     *
     * @param addonDir addons 目录绝对路径
     * @param enable true 启用 / false 禁用
     * @param fileNames 待操作文件名列表
     * @return 与入参一一对应的结果
     * @throws IllegalArgumentException addons 目录无效（单项异常不会中断批量）
     * 副作用：逐个移动 VPK 及伴随文件。
     */
    @Override
    public List<BatchOpResult> batchToggle(String addonDir, boolean enable, List<String> fileNames) {
        Path root = Paths.get(addonDir);
        if (!Files.isDirectory(root)) {
            throw new IllegalArgumentException("addons 目录无效：" + addonDir);
        }
        List<BatchOpResult> results = new ArrayList<>();
        for (String fileName : fileNames) {
            try {
                toggle(addonDir, fileName);
                results.add(new BatchOpResult(fileName, BatchOpStatusEnum.SUCCESS, enable ? "已启用" : "已禁用"));
            } catch (Exception e) {
                log.warn("批量操作单项失败: {} - {}", fileName, e.getMessage());
                results.add(new BatchOpResult(fileName, BatchOpStatusEnum.FAILED, e.getMessage()));
            }
        }
        return results;
    }

    /**
     * 把选中的 Mod 移动到用户指定目录，移动后文件已离开 addons，游戏不再加载。
     *
     * <p>与启停的区别：目标目录任意，因此需要清理标签索引、解析缓存与 addonlist 条目；
     * 目标目录已有同名文件时该文件失败，不覆盖。
     *
     * @param addonDir  addons 目录绝对路径
     * @param fileNames 待移动的 .vpk 文件名列表（仅 base name）
     * @param targetDir 目标目录绝对路径，不存在时自动创建
     * @return 成功数与逐项失败说明
     * @throws IllegalArgumentException addons 目录或目标目录非法、文件列表为空
     * @throws IOException              创建目标目录失败
     * 副作用：移动 VPK 与同名伴随文件；清理 SQLite 索引与 addonlist 条目。
     */
    @Override
    public ModMoveResult moveToDirectory(String addonDir, List<String> fileNames, String targetDir) throws IOException {
        Path root = Paths.get(addonDir);
        if (!Files.isDirectory(root)) {
            throw new IllegalArgumentException("addons 目录无效：" + addonDir);
        }
        if (fileNames == null || fileNames.isEmpty()) {
            throw new IllegalArgumentException("文件名列表为空");
        }
        if (targetDir == null || targetDir.isBlank()) {
            throw new IllegalArgumentException("目标目录为空");
        }

        Path target = Paths.get(targetDir).toAbsolutePath().normalize();
        if (root.toAbsolutePath().normalize().equals(target)) {
            throw new IllegalArgumentException("目标目录不能是 addons 本身");
        }
        Files.createDirectories(target);

        int success = 0;
        List<String> errors = new ArrayList<>();
        for (String fileName : fileNames) {
            if (fileName == null || fileName.isBlank()) {
                continue;
            }
            try {
                moveOut(root, fileName, target);
                success++;
            } catch (Exception e) {
                log.warn("移动 Mod 失败: {} -> {}（{}）", fileName, target, e.getMessage());
                errors.add(fileName + "：" + e.getMessage());
            }
        }
        log.info("Mod 移动完成: 成功 {}，失败 {}", success, errors.size());
        return new ModMoveResult(success, errors);
    }

    /** 移动单个文件到目标目录，并清理在线索引 */
    private void moveOut(Path root, String fileName, Path targetDir) throws IOException {
        Path source = findSource(root, fileName);
        Path target = targetDir.resolve(fileName);
        if (Files.exists(target)) {
            throw new IllegalStateException("目标目录已存在同名文件：" + fileName);
        }
        Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        moveSidecar(source, target);
        // 文件已离开 addons，在线索引同步清理；失败只记日志，不影响文件已移动的事实
        try {
            tagIndexStore.delete(fileName);
        } catch (Exception e) {
            log.warn("清理 Mod 标签索引失败: {}", fileName, e);
        }
        try {
            modLoadOrderService.removeEntry(root.toString(), fileName);
        } catch (Exception e) {
            log.warn("清理 addonlist 条目失败: {}", fileName, e);
        }
        try {
            modMetaRepository.deleteMeta(fileName.toLowerCase(Locale.ROOT));
        } catch (Exception e) {
            log.warn("清理 Mod 元数据缓存失败: {}", fileName, e);
        }
    }
}
