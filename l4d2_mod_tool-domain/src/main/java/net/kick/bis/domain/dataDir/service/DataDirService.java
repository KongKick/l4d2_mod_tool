package net.kick.bis.domain.dataDir.service;

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.dataDir.model.valobj.DataDirStatus;
import net.kick.bis.types.common.DataDirs;
import net.kick.bis.types.enums.DataDirModeEnum;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * 数据目录管理实现。
 *
 * <p>所有路径来自 {@link DataDirs}，该类的系统属性由启动引导在容器启动前写入；
 * 本服务只做查询与请求登记，不直接移动数据。
 *
 * <p>生命周期：Spring 单例（@Service），无内存状态。
 * 线程安全：只读目录与写单个请求文件，并发切换请求以最后一次为准。
 */
@Slf4j
@Service
public class DataDirService implements IDataDirService {

    @Override
    public DataDirStatus status() {
        DataDirs.DataDirResolution resolution = DataDirs.resolution();
        DataDirs.DataDirChoice pending = DataDirs.readPendingChange();
        Path root = resolution.root();
        return DataDirStatus.builder()
                .dataDir(root.toString())
                .databaseFile(DataDirs.databaseFile().toString())
                .snapshotDir(DataDirs.snapshots().toString())
                .recycleDir(DataDirs.recycle().toString())
                .logDir(DataDirs.logs().toString())
                .mode(resolution.mode())
                .portable(resolution.portable())
                .defaultDir(DataDirs.defaultRoot().toString())
                .portableDir(DataDirs.portableCandidate().toString())
                .portableAvailable(DataDirs.isPortableAvailable())
                .pendingDir(pending == null ? null : pending.path().toString())
                .warning(resolution.warning())
                .databaseBytes(sizeOf(DataDirs.databaseFile()))
                .snapshotBytes(sizeOfTree(DataDirs.snapshots()))
                .recycleBytes(sizeOfTree(DataDirs.recycle()))
                .build();
    }

    @Override
    public void requestChange(String target) throws IOException {
        DataDirs.DataDirResolution current = DataDirs.resolution();
        if (current.portable()) {
            throw new IllegalArgumentException("便携模式下数据目录跟随程序目录，不能修改");
        }
        Path targetPath = target == null || target.isBlank()
                ? DataDirs.defaultRoot()
                : Path.of(target).toAbsolutePath().normalize();
        if (targetPath.equals(current.root())) {
            throw new IllegalArgumentException("目标目录与当前数据目录相同");
        }
        if (Files.exists(targetPath) && !Files.isDirectory(targetPath)) {
            throw new IllegalArgumentException("目标路径不是目录：" + targetPath);
        }
        Files.createDirectories(targetPath);
        if (!DataDirs.isWritable(targetPath)) {
            throw new IllegalArgumentException("目标目录不可写：" + targetPath);
        }
        DataDirs.requestChange(targetPath.toString());
        log.info("已登记数据目录切换请求：{} -> {}", current.root(), targetPath);
    }

    @Override
    public boolean cancelPendingChange() throws IOException {
        return DataDirs.cancelPendingChange();
    }

    /** 单文件大小；不存在返回 0 */
    private long sizeOf(Path file) {
        try {
            return Files.isRegularFile(file) ? Files.size(file) : 0L;
        } catch (IOException e) {
            return 0L;
        }
    }

    /** 目录累计大小；不存在返回 0 */
    private long sizeOfTree(Path dir) {
        if (!Files.isDirectory(dir)) {
            return 0L;
        }
        long total = 0L;
        try (Stream<Path> stream = Files.walk(dir)) {
            for (Path path : stream.filter(Files::isRegularFile).toList()) {
                try {
                    total += Files.size(path);
                } catch (IOException ignored) {
                    // 单个文件读取失败不计入，不影响整体统计
                }
            }
        } catch (IOException e) {
            return total;
        }
        return total;
    }
}
