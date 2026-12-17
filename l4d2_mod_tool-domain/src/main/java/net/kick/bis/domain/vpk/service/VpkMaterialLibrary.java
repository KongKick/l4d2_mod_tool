package net.kick.bis.domain.vpk.service;

/*
 * 文件职责：跨 VPK 的材质/贴图查找——当前 VPK 找不到的材质，依次到同目录其他 VPK、游戏本体 VPK 里找。
 * 所属领域：vpk。
 * 关键依赖：VpkArchive（读取）、VpkModelDecoder.Source（对外形态）。
 * 数据流：候选 VPK 列表 → 逐个建立“小写路径 → 条目”索引（只索引 materials/ 下的条目）→ 按优先级取第一个命中。
 * 边界：只读；不缓存文件句柄（不占用可能被本工具删除或替换的 Mod 文件）；不解析材质格式。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.vpk.service.support.VpkArchive;
import net.kick.bis.domain.vpk.service.support.VpkModelDecoder;
import net.kick.bis.domain.vpk.service.support.VpkSources;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 跨 VPK 材质库。
 *
 * <p>为什么需要：实测同一 VPK 内只能找到约 13% 模型材质对应的材质文件，绝大多数 Mod 的贴图放在
 * 同目录的其他 VPK 或游戏本体里。查找顺序与游戏一致——Mod 的 VPK 优先于游戏本体。
 *
 * <p>缓存约定：
 * <ul>
 *   <li>缓存内容：每个 VPK 文件的「materials/ 下条目路径 → 条目」索引，不缓存文件句柄。</li>
 *   <li>失效条件：按文件判断——每次创建来源时核对修改时间与大小，任一变化就重建该文件的索引；
 *       同一个来源对象内部使用创建时的快照，不再重复访问磁盘。</li>
 *   <li>容量上限：最多缓存 {@value #MAX_CACHED_FILES} 个文件，超出后整体清空，下次访问时按需重建。</li>
 *   <li>失败处理：无法打开的 VPK 记为空索引并跳过，不影响其他文件的查找。</li>
 * </ul>
 *
 * <p>生命周期：Spring 单例（@Component）。
 * 线程安全：fileIndexes 是 ConcurrentHashMap；索引建成后只读，并发重建同一个文件时后写入者覆盖，结果一致。
 * 持有的可变状态：fileIndexes（VPK 文件 → 材质路径索引）。
 */
@Slf4j
@Component
public class VpkMaterialLibrary {

    /** 最多缓存索引的 VPK 文件数 */
    static final int MAX_CACHED_FILES = 1024;
    /** 单张贴图允许的最大字节数 */
    private static final long MAX_TEXTURE_BYTES = 32L * 1024 * 1024;
    private static final String MATERIALS_PREFIX = "materials/";
    private static final String GAME_ARCHIVE_NAME = "pak01_dir.vpk";
    private static final Pattern VOLUME_NAME = Pattern.compile("_\\d{3}\\.vpk$", Pattern.CASE_INSENSITIVE);

    private final ConcurrentHashMap<Path, FileIndex> fileIndexes = new ConcurrentHashMap<>();

    /** 单个 VPK 文件的材质路径索引，以及建立索引时的文件状态 */
    private static final class FileIndex {

        private final long lastModified;
        private final long size;
        private final Map<String, VpkArchive.Entry> materials;

        private FileIndex(long lastModified, long size, Map<String, VpkArchive.Entry> materials) {
            this.lastModified = lastModified;
            this.size = size;
            this.materials = materials;
        }
    }

    /** 候选 VPK 及其来源说明 */
    private record Candidate(String origin, Path file, FileIndex index) {
    }

    /**
     * 创建材质来源：当前 VPK 之外的其他 VPK（同目录其他 VPK → workshop 的上级 addons 目录 → 游戏本体）。
     *
     * <p>当前 VPK 自身由调用方作为更高优先级的来源提供，这里不重复包含。
     *
     * @param currentVpk 当前浏览的 VPK 文件
     * @return 来源对象；每次调用返回新的实例，候选文件与索引在创建时确定
     * 副作用：首次访问某个 VPK 时会打开它并建立索引，只读不写。
     */
    public VpkModelDecoder.Source source(Path currentVpk) throws IOException {
        Path current = currentVpk.toAbsolutePath().normalize();
        List<Candidate> candidates = new ArrayList<>();
        for (Path file : candidates(current)) {
            if (!file.equals(current)) {
                candidates.add(new Candidate(origin(file), file, fileIndex(file)));
            }
        }
        return new VpkModelDecoder.Source() {
            @Override
            public boolean exists(String entryPath) {
                return locate(entryPath) != null;
            }

            @Override
            public byte[] read(String entryPath) throws IOException {
                Candidate candidate = locate(entryPath);
                if (candidate == null) {
                    return null;
                }
                try (VpkArchive archive = VpkArchive.open(candidate.file())) {
                    VpkArchive.Entry entry = archive.findByPath(entryPath);
                    if (entry == null) {
                        return null;
                    }
                    // 游戏本体的 VPK 是多卷形式，外部卷条目按同目录的 xxx_NNN.vpk 读取
                    return VpkArchive.isEmbedded(entry) ? archive.read(entry) : archive.readAcrossVolumes(entry);
                }
            }

            @Override
            public String origin(String entryPath) {
                Candidate candidate = locate(entryPath);
                return candidate == null ? null : candidate.origin();
            }

            private Candidate locate(String entryPath) {
                if (entryPath == null || entryPath.isBlank()) {
                    return null;
                }
                String key = VpkSources.normalize(entryPath);
                for (Candidate candidate : candidates) {
                    VpkArchive.Entry entry = candidate.index().materials.get(key);
                    if (entry != null && VpkArchive.totalSize(entry) <= MAX_TEXTURE_BYTES) {
                        return candidate;
                    }
                }
                return null;
            }
        };
    }

    /**
     * 按查找优先级列出候选 VPK：当前目录的其他 VPK，workshop 目录时再加上级 addons 目录，
     * 最后是游戏本体各目录下的 pak01_dir.vpk。
     */
    private List<Path> candidates(Path current) throws IOException {
        List<Path> files = new ArrayList<>();
        Path directory = current.getParent();
        Path addonDir = null;
        if (directory != null) {
            files.addAll(vpkFiles(directory));
            if ("addons".equalsIgnoreCase(fileName(directory))) {
                addonDir = directory;
            } else if ("workshop".equalsIgnoreCase(fileName(directory)) && directory.getParent() != null
                    && "addons".equalsIgnoreCase(fileName(directory.getParent()))) {
                addonDir = directory.getParent();
                files.addAll(vpkFiles(addonDir));
            }
        }
        if (addonDir != null && addonDir.getParent() != null) {
            files.addAll(gameArchives(addonDir.getParent()));
        }
        return files;
    }

    /** 目录下带目录树的 VPK 文件（普通单卷 VPK 与 xxx_dir.vpk），不含 xxx_NNN.vpk 数据卷 */
    private List<Path> vpkFiles(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        List<Path> files = new ArrayList<>();
        try (Stream<Path> stream = Files.list(directory)) {
            stream.filter(Files::isRegularFile)
                    .filter(file -> fileName(file).toLowerCase(Locale.ROOT).endsWith(".vpk"))
                    .filter(file -> !VOLUME_NAME.matcher(fileName(file)).find())
                    .map(file -> file.toAbsolutePath().normalize())
                    .forEach(files::add);
        }
        files.sort(Comparator.comparing(file -> fileName(file).toLowerCase(Locale.ROOT)));
        return files;
    }

    /** 游戏目录下各子目录（left4dead2、left4dead2_dlc*、update…）里的 pak01_dir.vpk */
    private List<Path> gameArchives(Path gameRoot) throws IOException {
        if (!Files.isDirectory(gameRoot)) {
            return List.of();
        }
        List<Path> files = new ArrayList<>();
        try (Stream<Path> stream = Files.list(gameRoot)) {
            stream.filter(Files::isDirectory)
                    .map(dir -> dir.resolve(GAME_ARCHIVE_NAME))
                    .filter(Files::isRegularFile)
                    .map(file -> file.toAbsolutePath().normalize())
                    .forEach(files::add);
        }
        files.sort(Comparator.comparing(file -> fileName(file.getParent())));
        return files;
    }

    /** 取某个 VPK 文件的材质索引；文件在建立索引后被修改过则重建 */
    private FileIndex fileIndex(Path file) throws IOException {
        BasicFileAttributes attributes = Files.readAttributes(file, BasicFileAttributes.class);
        long lastModified = attributes.lastModifiedTime().toMillis();
        long size = attributes.size();
        FileIndex cached = fileIndexes.get(file);
        if (cached != null && cached.lastModified == lastModified && cached.size == size) {
            return cached;
        }
        FileIndex built = buildIndex(file, lastModified, size);
        if (fileIndexes.size() >= MAX_CACHED_FILES) {
            fileIndexes.clear();
        }
        fileIndexes.put(file, built);
        return built;
    }

    private FileIndex buildIndex(Path file, long lastModified, long size) {
        Map<String, VpkArchive.Entry> materials = new HashMap<>();
        try (VpkArchive archive = VpkArchive.open(file)) {
            for (VpkArchive.Entry entry : archive.entries()) {
                String path = entry.path();
                if (path.regionMatches(true, 0, MATERIALS_PREFIX, 0, MATERIALS_PREFIX.length())) {
                    materials.putIfAbsent(VpkSources.normalize(path), entry);
                }
            }
        } catch (IOException e) {
            // 无法读取的 VPK 不参与查找；不影响其他文件
            log.debug("跳过无法读取的 VPK: {}（{}）", file, e.getMessage());
        }
        return new FileIndex(lastModified, size, Collections.unmodifiableMap(materials));
    }

    /** 来源说明：所在目录名 + 文件名，如 addons/3850512590.vpk、left4dead2/pak01_dir.vpk */
    private static String origin(Path file) {
        Path parent = file.getParent();
        return (parent == null ? "" : fileName(parent) + "/") + fileName(file);
    }

    private static String fileName(Path path) {
        return path.getFileName() == null ? "" : path.getFileName().toString();
    }
}
