package net.kick.bis.config;

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.types.common.DataDirs;
import net.kick.bis.types.enums.DataDirModeEnum;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/*
 * 文件职责：在 Spring 启动前确定数据根目录，处理便携模式与目录切换（含数据迁移）。
 * 所属层：app 启动引导，不属于任何业务模块。
 * 关键依赖：types 的 DataDirs（布局与选择文件契约）与 DataDirModeEnum。
 * 数据流：选择文件 / 便携目录 / 旧版目录 → 迁移 → 写入系统属性 → 后续数据源与日志按属性落盘。
 *
 * 为什么必须在 Spring 之前：数据源 URL 与日志路径都依赖数据根目录，
 * 容器启动后无法更改，因此迁移与切换都安排在进程启动的最开始执行。
 */

/**
 * 数据目录启动引导。
 *
 * <p>解析优先级（从高到低）：
 * <ol>
 *   <li>外部显式指定的 {@code -Dl4d2.data.dir}（测试/调试用，跳过解析）</li>
 *   <li>待生效的切换请求 {@code data-dir-pending.txt}：先迁移再切换</li>
 *   <li>用户显式选择 {@code data-dir.txt}（含「恢复默认」，因此优先于便携检测）</li>
 *   <li>便携模式：程序目录下的 {@code data} 文件夹存在且可写</li>
 *   <li>旧版目录：用户目录下的 {@code .l4d2-mod-tool}（保证升级后数据不丢）</li>
 *   <li>默认目录：Windows 为 {@code %LOCALAPPDATA%/l4d2-mod-tool}</li>
 * </ol>
 *
 * <p>生命周期：纯静态，仅在 {@code Application.main} 开头调用一次。
 * <p>线程安全：启动期单线程执行；使用 synchronized 防御重复调用。
 */
@Slf4j
public final class DataDirBootstrap {

    /** 已执行标记：重复调用直接返回 */
    private static boolean prepared;

    /** 解析结果 */
    private static DataDirs.DataDirResolution result;

    private DataDirBootstrap() {
    }

    /**
     * 解析并应用数据目录，创建子目录并写入系统属性。
     *
     * @return 解析结果；迁移失败时 warning 非空，但不会阻断启动
     * @throws IOException 最终目录无法创建（此时无法继续启动）
     */
    public static synchronized DataDirs.DataDirResolution prepare() throws IOException {
        if (prepared && result != null) {
            return result;
        }
        prepared = true;

        // 1) 外部显式指定：测试与多实例调试用，完全跳过解析与迁移
        String override = System.getProperty(DataDirs.DATA_DIR_PROPERTY);
        if (override != null && !override.isBlank()) {
            Path root = Path.of(override).toAbsolutePath().normalize();
            DataDirs.applyProperties(root, DataDirModeEnum.CUSTOM, false);
            DataDirs.createLayout(root);
            result = new DataDirs.DataDirResolution(root, DataDirModeEnum.CUSTOM, false, null, false, null);
            DataDirs.setResolution(result);
            return result;
        }

        Path defaultRoot = DataDirs.defaultRoot();
        Path legacyRoot = DataDirs.legacyDataRoot();

        // 2) 待生效的切换请求：迁移成功才切换，失败保留请求等下次启动重试
        DataDirs.DataDirChoice pending = DataDirs.readPendingChange();
        if (pending != null) {
            Path current = resolveCurrent(defaultRoot, legacyRoot);
            String error = migrate(current, pending.path());
            if (error == null) {
                DataDirs.writeChoice(pending);
                DataDirs.clearPendingChange();
                result = apply(pending.path(), pending.mode(), pending.mode() == DataDirModeEnum.PORTABLE,
                        null, true, pending.path().toString());
                log.info("数据目录已切换并迁移到 {}", pending.path());
                return result;
            }
            result = apply(current, DataDirs.modeOf(current), DataDirs.isPortableRoot(current),
                    "数据目录迁移失败：" + error, false, pending.path().toString());
            log.error("数据目录迁移失败，本次继续使用 {}：{}", current, error);
            return result;
        }

        // 3) 用户显式选择（含恢复默认）
        DataDirs.DataDirChoice chosen = DataDirs.readChoice();
        if (chosen != null) {
            result = apply(chosen.path(), chosen.mode(), chosen.mode() == DataDirModeEnum.PORTABLE,
                    null, false, null);
            return result;
        }
        // 4) 便携模式
        if (DataDirs.isPortableAvailable()) {
            Path portable = DataDirs.portableCandidate();
            result = apply(portable, DataDirModeEnum.PORTABLE, true, null, false, null);
            return result;
        }
        // 5) 旧版目录：只在存在数据库时接管，避免空目录顶掉新默认位置
        if (Files.isRegularFile(legacyRoot.resolve("l4d2.db"))) {
            result = apply(legacyRoot, DataDirModeEnum.LEGACY, false, null, false, null);
            return result;
        }
        // 6) 默认目录
        result = apply(defaultRoot, DataDirModeEnum.DEFAULT, false, null, false, null);
        return result;
    }

    /** 结果（未调用 prepare 时返回按当前属性推导的值） */
    public static DataDirs.DataDirResolution result() {
        return result != null ? result : DataDirs.resolution();
    }

    // ==================== 内部实现 ====================

    /** 写属性、建布局、记录结果 */
    private static DataDirs.DataDirResolution apply(Path root, DataDirModeEnum mode, boolean portable,
                                                   String warning, boolean migrated, String pendingPath)
            throws IOException {
        Path normalized = root.toAbsolutePath().normalize();
        DataDirs.applyProperties(normalized, mode, portable);
        DataDirs.createLayout(normalized);
        DataDirs.DataDirResolution value =
                new DataDirs.DataDirResolution(normalized, mode, portable, warning, migrated, pendingPath);
        DataDirs.setResolution(value);
        log.info("数据目录: {}（{}）", normalized, mode.getDesc());
        return value;
    }

    /** 不含切换请求时的当前目录 */
    private static Path resolveCurrent(Path defaultRoot, Path legacyRoot) {
        DataDirs.DataDirChoice chosen = DataDirs.readChoice();
        if (chosen != null) {
            return chosen.path();
        }
        if (DataDirs.isPortableAvailable()) {
            return DataDirs.portableCandidate();
        }
        if (Files.isRegularFile(legacyRoot.resolve("l4d2.db"))) {
            return legacyRoot;
        }
        return defaultRoot;
    }

    /**
     * 把旧数据目录迁移到新目录。
     *
     * <p>只迁移需要保留的数据：数据库、快照、回收站、备份；日志不迁移。
     * 目标已存在同名文件时跳过，不覆盖。
     *
     * @return 成功返回 null，失败返回原因
     */
    private static String migrate(Path from, Path to) {
        try {
            if (from.equals(to)) {
                return null;
            }
            Files.createDirectories(to);
            copyDatabase(from, to);
            copyTree(from.resolve("snapshots"), to.resolve("snapshots"));
            copyTree(from.resolve("recycle"), to.resolve("recycle"));
            copyTree(from.resolve("backups"), to.resolve("backups"));
            return null;
        } catch (Exception e) {
            return e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }

    /** 复制 SQLite 主库与 WAL 旁路文件 */
    private static void copyDatabase(Path from, Path to) throws IOException {
        for (String suffix : List.of("", "-wal", "-shm")) {
            Path source = from.resolve("l4d2.db" + suffix);
            if (!Files.isRegularFile(source)) {
                continue;
            }
            Path target = to.resolve(source.getFileName().toString());
            if (Files.exists(target)) {
                continue;
            }
            Files.copy(source, target, StandardCopyOption.COPY_ATTRIBUTES);
        }
    }

    /** 递归复制目录；目标已存在的文件跳过 */
    private static void copyTree(Path from, Path to) throws IOException {
        if (!Files.isDirectory(from)) {
            return;
        }
        List<Path> items = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(from)) {
            stream.forEach(items::add);
        }
        for (Path source : items) {
            Path relative = from.relativize(source);
            Path target = to.resolve(relative.toString());
            if (Files.isDirectory(source)) {
                Files.createDirectories(target);
            } else if (Files.isRegularFile(source) && !Files.exists(target)) {
                Path parent = target.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.copy(source, target, StandardCopyOption.COPY_ATTRIBUTES);
            }
        }
    }
}
