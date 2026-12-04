package net.kick.bis.infrastructure.adapter.repository;

/*
 * 文件职责：数据目录残留文件的统计与清理（实现 domain.maintenance 的 IMaintenanceFilePort）。
 * 所属层：infrastructure 适配器层。
 * 关键依赖：DataDirs（数据目录布局）。
 * 数据来源/去向：只操作 dataRoot/download-temp 与 dataRoot/snapshots 下的临时项。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.maintenance.adapter.repository.IMaintenanceFilePort;
import net.kick.bis.domain.maintenance.model.valobj.DirStat;
import net.kick.bis.types.common.DataDirs;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * 数据目录残留清理。
 *
 * <p>范围严格限定：
 * <ul>
 *   <li>{@code download-temp/}：下载半成品 .part，正常完成会自行删除</li>
 *   <li>{@code snapshots/.creating-*}、{@code .staging-*}、{@code .restore-backup-*}：
 *       快照流程异常退出留下的临时目录，正式快照目录名是 {@code snap_} 前缀</li>
 * </ul>
 * 不触碰 recycle/、backups/、logs/ 与正式快照。
 *
 * <p>生命周期：Spring 单例（@Component），无内存状态；线程安全：只做文件系统操作，幂等。
 */
@Slf4j
@Component
public class MaintenanceFileAdapter implements IMaintenanceFilePort {

    /** 快照目录下需要清理的临时目录前缀 */
    private static final List<String> SNAPSHOT_TEMP_PREFIXES = List.of(
            ".creating-", ".staging-", ".restore-backup-");

    /** 下载临时目录名 */
    private static final String DOWNLOAD_TEMP_DIR = "download-temp";

    @Override
    public DirStat scanDownloadTemp() {
        Path dir = DataDirs.dataRoot().resolve(DOWNLOAD_TEMP_DIR);
        if (!Files.isDirectory(dir)) {
            return DirStat.empty();
        }
        long count = 0L;
        long bytes = 0L;
        try (Stream<Path> stream = Files.list(dir)) {
            for (Path file : stream.filter(Files::isRegularFile).toList()) {
                count += 1;
                bytes += sizeOf(file);
            }
        } catch (IOException e) {
            log.warn("统计下载临时文件失败: {}", dir, e);
        }
        return new DirStat(count, bytes);
    }

    @Override
    public int cleanDownloadTemp() {
        Path dir = DataDirs.dataRoot().resolve(DOWNLOAD_TEMP_DIR);
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        int removed = 0;
        try (Stream<Path> stream = Files.list(dir)) {
            for (Path file : stream.filter(Files::isRegularFile).toList()) {
                try {
                    if (Files.deleteIfExists(file)) {
                        removed += 1;
                    }
                } catch (IOException e) {
                    log.warn("删除下载临时文件失败: {}", file, e);
                }
            }
        } catch (IOException e) {
            log.warn("遍历下载临时目录失败: {}", dir, e);
        }
        return removed;
    }

    @Override
    public DirStat scanSnapshotTemp() {
        List<Path> dirs = snapshotTempDirs();
        long bytes = 0L;
        for (Path dir : dirs) {
            bytes += sizeOfTree(dir);
        }
        return new DirStat(dirs.size(), bytes);
    }

    @Override
    public int cleanSnapshotTemp() {
        int removed = 0;
        for (Path dir : snapshotTempDirs()) {
            try {
                deleteTree(dir);
                removed += 1;
            } catch (IOException e) {
                log.warn("删除快照临时目录失败: {}", dir, e);
            }
        }
        return removed;
    }

    /** 列出快照根目录下的临时残留目录 */
    private List<Path> snapshotTempDirs() {
        Path root = DataDirs.snapshots();
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.list(root)) {
            return stream.filter(Files::isDirectory)
                    .filter(dir -> SNAPSHOT_TEMP_PREFIXES.stream()
                            .anyMatch(prefix -> dir.getFileName().toString().startsWith(prefix)))
                    .toList();
        } catch (IOException e) {
            log.warn("扫描快照临时目录失败: {}", root, e);
            return List.of();
        }
    }

    /** 单文件大小；读取失败按 0 计 */
    private long sizeOf(Path file) {
        try {
            return Files.size(file);
        } catch (IOException e) {
            return 0L;
        }
    }

    /** 目录累计大小 */
    private long sizeOfTree(Path dir) {
        long total = 0L;
        try (Stream<Path> stream = Files.walk(dir)) {
            for (Path path : stream.filter(Files::isRegularFile).toList()) {
                total += sizeOf(path);
            }
        } catch (IOException e) {
            log.debug("统计目录大小失败: {}", dir, e);
        }
        return total;
    }

    /** 递归删除目录：先删子项再删自身 */
    private void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        if (Files.isDirectory(dir)) {
            try (Stream<Path> stream = Files.list(dir)) {
                for (Path child : stream.toList()) {
                    deleteTree(child);
                }
            }
        }
        Files.deleteIfExists(dir);
    }
}
