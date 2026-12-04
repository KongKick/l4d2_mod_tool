package net.kick.bis.domain.conflict.service;

/*
 * 文件职责：Mod 冲突检测，扫描 addons 根目录与 workshop 下的 VPK，按「内部文件路径重复」聚合冲突组并分级。
 * 所属层：领域服务层（domain.conflict），由 ConflictController 调用。
 * 关键依赖：领域层 VpkParser（读取 VPK 索引与标题）与领域冲突模型。
 * 数据流：Path → 逐个 VPK 建立索引（路径集合）→ 路径首次归属者比对 → 按 VPK 组合聚合 → 冲突结果列表。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.conflict.model.valobj.ConflictGroup;
import net.kick.bis.domain.conflict.model.valobj.ConflictResult;
import net.kick.bis.domain.conflict.model.valobj.ConflictVpk;
import net.kick.bis.domain.vpk.service.support.VpkParser;
import net.kick.bis.types.common.FileTypeConstants;
import net.kick.bis.types.enums.ConflictSeverityEnum;
import net.kick.bis.types.enums.ModLocationEnum;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Mod 冲突检测。
 *
 * <p>只扫描 addons 根目录与 workshop（不含 disabled），把「同一批 VPK 内出现相同内部路径」
 * 聚合成一组，严重程度按文件类型分级：
 * - critical：地图 .bsp/.nav、missions/*.txt、scripts/*.txt、particles_manifest、soundmixers
 * - warning：vscripts、.phy、.vtx/.vvd、字体、sound.cache、resource/*.res 等
 * - info：其余（材质、模型、音效等）
 *
 * <p>生命周期：Spring 单例（@Service），无可变字段，可被并发请求复用。
 * 线程安全：单个 check 调用内部使用 parallelStream + 显式锁合并共享 Map；多个 check 并发互不影响，
 * 但都会争用 ForkJoin 公共线程池与磁盘 IO。
 *
 * <p>持有的可变状态：无（所有集合均为方法内局部变量）。
 */
@Slf4j
@Service
public class ConflictService implements IConflictService {

    private static final int FILE_LIST_LIMIT = 2000;

    /**
     * 扫描 addons 根目录与 workshop 下的全部 VPK，按重复内部路径聚合冲突组，并按严重程度排序返回。
     *
     * @param addonDir addons 根目录
     * @return 冲突组、扫描的 VPK 数量与总冲突数；目录不存在时返回空结果
     * @throws IOException 列出目录失败
     * 副作用：只读（解析 VPK 目录树）；内部使用 parallelStream 并行解析
     */
    @Override
    public ConflictResult check(Path addonDir) throws IOException {
        Path workshopDir = addonDir.resolve(ModLocationEnum.WORKSHOP.getValue());
        List<Path> vpkPaths = new ArrayList<>();
        vpkPaths.addAll(listVpks(addonDir));
        vpkPaths.addAll(listVpks(workshopDir));

        if (vpkPaths.isEmpty()) {
            return ConflictResult.builder().totalConflicts(0).scannedVpks(0)
                    .conflictGroups(new ArrayList<>()).build();
        }

        // firstOwner 用普通 HashMap + 外部锁合并，因为多个 VPK 并行写同一个路径归属；冲突归属用 TreeSet 保证顺序稳定
        Object lock = new Object();
        Map<String, String> firstOwner = new HashMap<>();
        Map<String, Set<String>> conflictOwners = new HashMap<>();
        Map<String, String> titles = new ConcurrentHashMap<>();
        Map<String, ModLocationEnum> locations = new ConcurrentHashMap<>();

        vpkPaths.parallelStream().forEach(path -> {
            // TODO(重构): 目录扫描与 VPK 解析逻辑与 ModelStatsService / ModManageService 重复，且这里用公共 ForkJoinPool + 全局 synchronized 锁合并结果，VPK 多时锁竞争明显；建议抽出公共 VPK 扫描器并改用独立线程池 + 局部 Map 合并。
            String vpkPath = path.toString();
            titles.put(vpkPath, "");
            locations.put(vpkPath, isInside(addonDir, path) ? ModLocationEnum.ROOT : ModLocationEnum.WORKSHOP);
            VpkParser.VpkIndex index;
            try {
                index = VpkParser.index(path);
            } catch (Exception e) {
                log.warn("冲突检测跳过 VPK: {}（{}）", path, e.getMessage());
                return;
            }
            titles.put(vpkPath, index.title() == null ? "" : index.title());
            for (String file : index.filePaths()) {
                String key = normalize(file);
                if (ignored(key)) {
                    continue;
                }
                synchronized (lock) {
                    String owner = firstOwner.putIfAbsent(key, vpkPath);
                    if (owner == null || owner.equals(vpkPath)) {
                        continue;
                    }
                    Set<String> owners = conflictOwners.computeIfAbsent(key, k -> new TreeSet<>());
                    owners.add(owner);
                    owners.add(vpkPath);
                }
            }
        });

        Map<String, GroupAccumulator> groupMap = new HashMap<>();
        for (Map.Entry<String, Set<String>> entry : conflictOwners.entrySet()) {
            List<String> vpks = new ArrayList<>(entry.getValue());
            vpks.sort(Comparator.naturalOrder());
            String groupKey = String.join("|", vpks);
            GroupAccumulator acc = groupMap.computeIfAbsent(groupKey, k -> new GroupAccumulator());
            acc.fileCount++;
            if (acc.files.size() < FILE_LIST_LIMIT) {
                acc.files.add(entry.getKey());
            }
            ConflictSeverityEnum severity = severityOf(entry.getKey());
            if (rank(severity) > rank(acc.severity)) {
                acc.severity = severity;
            }
            vpks.forEach(v -> acc.vpks.add(v));
        }

        List<ConflictGroup> groups = new ArrayList<>();
        for (GroupAccumulator acc : groupMap.values()) {
            List<ConflictVpk> vpkFiles = new ArrayList<>();
            for (String path : acc.vpks) {
                Path p = Path.of(path);
                vpkFiles.add(ConflictVpk.builder()
                        .name(p.getFileName().toString())
                        .path(path)
                        .title(titles.getOrDefault(path, ""))
                        .location(locations.getOrDefault(path, ModLocationEnum.ROOT))
                        .build());
            }
            vpkFiles.sort(Comparator.comparing(ConflictVpk::getName, String.CASE_INSENSITIVE_ORDER));
            groups.add(ConflictGroup.builder()
                    .vpkFiles(vpkFiles)
                    .files(acc.files)
                    .fileCount(acc.fileCount)
                    .filesTruncated(acc.fileCount > acc.files.size())
                    .severity(acc.severity)
                    .build());
        }
        groups.sort(Comparator
                .comparingInt((ConflictGroup g) -> rank(g.getSeverity())).reversed()
                .thenComparing(Comparator.comparingInt(ConflictGroup::getFileCount).reversed()));

        return ConflictResult.builder()
                .totalConflicts(groups.size())
                .scannedVpks(vpkPaths.size())
                .conflictGroups(groups)
                .build();
    }

    /** 列出目录下的 .vpk 文件（目录不存在时返回空，按名称排序）；注意不会扫描 .disabled 等改名文件。 */
    private static List<Path> listVpks(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(FileTypeConstants.vpk()))
                    .sorted()
                    .toList();
        }
    }

    private static boolean isInside(Path parent, Path child) {
        return child.getParent() != null && child.getParent().equals(parent);
    }

    private static String normalize(String filePath) {
        return filePath.replace('\\', '/').trim().toLowerCase(Locale.ROOT);
    }

    private static boolean ignored(String filePath) {
        if (filePath.isEmpty()) {
            return true;
        }
        if (filePath.equals("addoninfo" + FileTypeConstants.txt()) || filePath.equals("addonimage" + FileTypeConstants.vtf())
                || filePath.equals("addonimage" + FileTypeConstants.jpg())) {
            return true;
        }
        return filePath.startsWith("materials/dev/") || filePath.startsWith("materials/temp/");
    }

    /** 按内部路径与扩展名判定冲突严重程度：CRITICAL / WARNING / INFO */
    private static ConflictSeverityEnum severityOf(String filePath) {
        String lower = filePath.toLowerCase(Locale.ROOT);

        if (lower.equals("particles/particles_manifest" + FileTypeConstants.txt()) || lower.equals("scripts/soundmixers" + FileTypeConstants.txt())) {
            return ConflictSeverityEnum.CRITICAL;
        }
        if (lower.endsWith(FileTypeConstants.bsp()) || lower.endsWith(FileTypeConstants.nav())) {
            return ConflictSeverityEnum.CRITICAL;
        }
        if (lower.startsWith("missions/") && lower.endsWith(FileTypeConstants.txt())) {
            return ConflictSeverityEnum.CRITICAL;
        }
        if (lower.startsWith("scripts/") && lower.endsWith(FileTypeConstants.txt())) {
            return lower.startsWith("scripts/vscripts/") ? ConflictSeverityEnum.WARNING : ConflictSeverityEnum.CRITICAL;
        }

        if (lower.equals("sound/sound" + FileTypeConstants.cache()) || lower.endsWith(FileTypeConstants.phy())) {
            return ConflictSeverityEnum.WARNING;
        }
        if (lower.startsWith("resource/") && lower.endsWith(FileTypeConstants.res())) {
            return ConflictSeverityEnum.WARNING;
        }
        if (lower.startsWith("scripts/vscripts/")) {
            return ConflictSeverityEnum.WARNING;
        }
        if (lower.endsWith(FileTypeConstants.vscript()) || lower.endsWith(FileTypeConstants.nut()) || lower.endsWith(FileTypeConstants.nuc())) {
            return ConflictSeverityEnum.WARNING;
        }
        if (lower.endsWith(FileTypeConstants.db()) || lower.endsWith(FileTypeConstants.vtx()) || lower.endsWith(FileTypeConstants.vvd())) {
            return ConflictSeverityEnum.WARNING;
        }
        if (lower.endsWith(FileTypeConstants.ttf()) || lower.endsWith(FileTypeConstants.otf())) {
            return ConflictSeverityEnum.WARNING;
        }
        return ConflictSeverityEnum.INFO;
    }

    private static int rank(ConflictSeverityEnum severity) {
        return severity.getRank();
    }

    private static class GroupAccumulator {
        final Set<String> vpks = new LinkedHashSet<>();
        final List<String> files = new ArrayList<>();
        int fileCount;
        ConflictSeverityEnum severity = ConflictSeverityEnum.INFO;
    }
}
