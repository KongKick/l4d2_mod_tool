package net.kick.bis.types.common;

import net.kick.bis.types.enums.DataDirModeEnum;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）。
 * 职责：统一数据目录的路径布局、系统属性契约与选择/请求文件的读写规则。
 * 使用方：app 启动引导 DataDirBootstrap（解析与迁移）、domain 的 DataDirService（状态与切换请求）、
 *        快照服务、回收站与日志配置。
 * 数据流：解析结果统一写入系统属性 l4d2.data.dir，运行期各模块只读该属性，不再重复判断。
 *
 * 说明：本类不做目录迁移（属于启动编排），只负责「目录在哪里」与「选择文件长什么样」。
 */

/**
 * 数据目录布局与契约。
 *
 * <p>所有持久化数据（SQLite、快照、回收站、备份、日志）都挂在同一个数据根目录下，
 * 便于整体迁移或做成便携版；Mod 与快照删除后也统一移入此处，回收站不再按盘就近存放。
 *
 * <p>目录结构：
 * <pre>
 * &lt;dataRoot&gt;/
 *   ├── l4d2.db          SQLite 数据库
 *   ├── snapshots/       快照
 *   ├── recycle/         回收站（文件型条目，后续所有可删数据统一走这里）
 *   ├── backups/         预留：导入覆盖前的临时备份
 *   └── logs/            运行日志
 * </pre>
 *
 * <p>选择文件（均放在默认目录下，避免「配置在库里、库又在新目录」的循环依赖）：
 * <ul>
 *   <li>{@code data-dir.txt}：用户显式选择，两行（模式 + 路径）；兼容早期单行路径写法</li>
 *   <li>{@code data-dir-pending.txt}：下次启动时执行的切换请求，格式相同</li>
 * </ul>
 */
public final class DataDirs {

    /** 运行期数据根目录的系统属性名 */
    public static final String DATA_DIR_PROPERTY = "l4d2.data.dir";

    /** 数据目录模式（default / portable / custom / legacy）系统属性 */
    public static final String DATA_DIR_MODE_PROPERTY = "l4d2.data.dir.mode";

    /** 便携模式标记系统属性：true 时设置页只读展示 */
    public static final String DATA_DIR_PORTABLE_PROPERTY = "l4d2.data.dir.portable";

    /** 日志目录系统属性；logback 通过 ${l4d2.log.dir} 读取 */
    public static final String LOG_DIR_PROPERTY = "l4d2.log.dir";

    /** 程序目录系统属性（由 Tauri 启动器传入） */
    public static final String APP_DIR_PROPERTY = "l4d2.app.dir";

    /** 程序目录环境变量（Tauri 拉起后端时设置，native 也生效） */
    public static final String APP_DIR_ENV = "L4D2_APP_DIR";

    /** 用户选择指针文件 */
    public static final String POINTER_FILE = "data-dir.txt";

    /** 待生效的切换请求文件 */
    public static final String PENDING_FILE = "data-dir-pending.txt";

    /** 程序目录下的便携数据目录名 */
    public static final String PORTABLE_DIR_NAME = "data";

    /** 未解析时的兜底目录名（用户目录下） */
    private static final String LEGACY_DIR_NAME = ".l4d2-mod-tool";

    /** 未解析时的兜底根目录 */
    private static final Path FALLBACK_ROOT =
            Paths.get(System.getProperty("user.home"), LEGACY_DIR_NAME).toAbsolutePath().normalize();

    /** 启动解析结果；未解析时为 null */
    private static DataDirResolution resolution;

    /** 工具类禁止实例化 */
    private DataDirs() {
    }

    /* ============================================================
       目录布局
       ============================================================ */

    /**
     * 数据根目录。
     *
     * @return 绝对路径；系统属性缺失时回退到用户目录下的 .l4d2-mod-tool
     */
    public static Path dataRoot() {
        String value = System.getProperty(DATA_DIR_PROPERTY);
        if (value != null && !value.isBlank()) {
            return Paths.get(value).toAbsolutePath().normalize();
        }
        return FALLBACK_ROOT;
    }

    /** SQLite 数据库文件 */
    public static Path databaseFile() {
        return dataRoot().resolve("l4d2.db");
    }

    /** 快照根目录 */
    public static Path snapshots() {
        return dataRoot().resolve("snapshots");
    }

    /** 回收站根目录（Mod、快照等可删数据统一存放于此） */
    public static Path recycle() {
        return dataRoot().resolve("recycle");
    }

    /** 覆盖类操作前的临时备份目录 */
    public static Path backups() {
        return dataRoot().resolve("backups");
    }

    /** 日志目录 */
    public static Path logs() {
        return dataRoot().resolve("logs");
    }

    /** 更新安装包目录：应用内下载的安装包落在这里，安装完成后可随时清理 */
    public static Path updates() {
        return dataRoot().resolve("updates");
    }

    /** 旧版数据目录（升级前的默认位置） */
    public static Path legacyDataRoot() {
        return FALLBACK_ROOT;
    }

    /** 默认数据目录：优先 %LOCALAPPDATA%，其他系统回退用户目录 */
    public static Path defaultRoot() {
        String localAppData = System.getenv("LOCALAPPDATA");
        if (localAppData != null && !localAppData.isBlank()) {
            return Paths.get(localAppData, "l4d2-mod-tool").toAbsolutePath().normalize();
        }
        return FALLBACK_ROOT;
    }

    /** 程序目录下的便携数据目录候选（不判断是否存在） */
    public static Path portableCandidate() {
        return appDir().resolve(PORTABLE_DIR_NAME).toAbsolutePath().normalize();
    }

    /** 当前解析结果；未解析时按当前属性/默认目录即时推导 */
    public static DataDirResolution resolution() {
        if (resolution != null) {
            return resolution;
        }
        Path root = dataRoot();
        return new DataDirResolution(root, modeOf(root), isPortableRoot(root), null, false, null);
    }

    /** 记录解析结果（由启动引导调用） */
    public static void setResolution(DataDirResolution value) {
        resolution = value;
    }

    /** 当前数据目录模式 */
    public static DataDirModeEnum mode() {
        return resolution().mode();
    }

    /** 是否便携模式 */
    public static boolean portable() {
        return resolution().portable();
    }

    /* ============================================================
       系统属性
       ============================================================ */

    /**
     * 把最终目录写入系统属性，运行期各模块统一读取。
     *
     * @param root     数据根目录
     * @param mode     模式
     * @param portable 是否便携模式
     */
    public static void applyProperties(Path root, DataDirModeEnum mode, boolean portable) {
        Path normalized = root.toAbsolutePath().normalize();
        System.setProperty(DATA_DIR_PROPERTY, normalized.toString());
        System.setProperty(DATA_DIR_MODE_PROPERTY, mode.getValue());
        System.setProperty(DATA_DIR_PORTABLE_PROPERTY, Boolean.toString(portable));
        System.setProperty(LOG_DIR_PROPERTY, normalized.resolve("logs").toString());
    }

    /**
     * 创建数据根目录与各子目录。
     *
     * @param root 数据根目录
     * @throws IOException 创建失败
     */
    public static void createLayout(Path root) throws IOException {
        Files.createDirectories(root);
        Files.createDirectories(root.resolve("logs"));
        Files.createDirectories(root.resolve("snapshots"));
        Files.createDirectories(root.resolve("recycle"));
        Files.createDirectories(root.resolve("backups"));
        Files.createDirectories(root.resolve("updates"));
    }

    /* ============================================================
       选择文件读写
       ============================================================ */

    /** 指针文件路径 */
    public static Path pointerFile(Path defaultRoot) {
        return defaultRoot.resolve(POINTER_FILE);
    }

    /** 待生效请求文件路径 */
    public static Path pendingFile(Path defaultRoot) {
        return defaultRoot.resolve(PENDING_FILE);
    }

    /** 读取用户选择指针；不存在或非法返回 null */
    public static DataDirChoice readChoice() {
        return readChoiceFile(pointerFile(defaultRoot()));
    }

    /** 读取待生效的切换请求；不存在或非法返回 null */
    public static DataDirChoice readPendingChange() {
        return readChoiceFile(pendingFile(defaultRoot()));
    }

    /** 是否有待生效的切换请求 */
    public static boolean hasPendingChange() {
        return Files.isRegularFile(pendingFile(defaultRoot()));
    }

    /**
     * 写用户选择指针；始终保留（含「恢复默认」），确保下次启动不被便携检测覆盖。
     *
     * @param choice 选择
     * @throws IOException 写入失败
     */
    public static void writeChoice(DataDirChoice choice) throws IOException {
        Path file = pointerFile(defaultRoot());
        Files.createDirectories(file.getParent());
        Files.writeString(file, formatChoice(choice), StandardCharsets.UTF_8);
    }

    /**
     * 登记目录切换请求：下次启动时迁移数据并切换。
     *
     * @param target 目标目录；空串表示恢复默认目录
     * @throws IOException 写入失败
     */
    public static void requestChange(String target) throws IOException {
        Path defaultRoot = defaultRoot();
        Path targetPath = target == null || target.isBlank()
                ? defaultRoot
                : Paths.get(target).toAbsolutePath().normalize();
        DataDirModeEnum mode = targetPath.equals(defaultRoot)
                ? DataDirModeEnum.DEFAULT
                : isPortableRoot(targetPath) ? DataDirModeEnum.PORTABLE : DataDirModeEnum.CUSTOM;
        Path file = pendingFile(defaultRoot);
        Files.createDirectories(file.getParent());
        Files.writeString(file, formatChoice(new DataDirChoice(mode, targetPath)), StandardCharsets.UTF_8);
    }

    /**
     * 取消待生效的切换请求。
     *
     * @return 是否确实删除了请求
     * @throws IOException 删除失败
     */
    public static boolean cancelPendingChange() throws IOException {
        return Files.deleteIfExists(pendingFile(defaultRoot()));
    }

    /**
     * 删除待生效请求（迁移成功后调用）。
     *
     * @throws IOException 删除失败
     */
    public static void clearPendingChange() throws IOException {
        Files.deleteIfExists(pendingFile(defaultRoot()));
    }

    /* ============================================================
       内部实现
       ============================================================ */

    /** 根据目录反推模式 */
    public static DataDirModeEnum modeOf(Path root) {
        if (root == null) {
            return DataDirModeEnum.DEFAULT;
        }
        if (root.equals(legacyDataRoot())) {
            return DataDirModeEnum.LEGACY;
        }
        if (root.equals(defaultRoot())) {
            return DataDirModeEnum.DEFAULT;
        }
        return isPortableRoot(root) ? DataDirModeEnum.PORTABLE : DataDirModeEnum.CUSTOM;
    }

    /**
     * 程序目录：优先系统属性，其次环境变量，最后用启动工作目录。
     *
     * <p>Tauri 拉起后端时会显式传入程序目录，因此工作目录兜底只影响开发/脚本场景。
     */
    public static Path appDir() {
        String property = System.getProperty(APP_DIR_PROPERTY);
        if (property != null && !property.isBlank()) {
            return Paths.get(property).toAbsolutePath().normalize();
        }
        String env = System.getenv(APP_DIR_ENV);
        if (env != null && !env.isBlank()) {
            return Paths.get(env).toAbsolutePath().normalize();
        }
        return Paths.get(System.getProperty("user.dir")).toAbsolutePath().normalize();
    }

    /** 目标根目录是否就是便携目录 */
    public static boolean isPortableRoot(Path root) {
        if (root == null) {
            return false;
        }
        return portableCandidate().equals(root.toAbsolutePath().normalize());
    }

    /** 便携模式标记文件名：打包成便携版时放在 data 目录下 */
    public static final String PORTABLE_MARKER_FILE = "portable.marker";

    /**
     * 便携目录是否可用。
     *
     * <p>只认显式标记：程序目录下的 data 文件夹必须是可写目录且包含 {@code portable.marker}。
     * 不根据「目录是否为空」推断，避免把程序目录里无关的 data 文件夹误当成数据目录。
     */
    public static boolean isPortableAvailable() {
        Path candidate = portableCandidate();
        return Files.isDirectory(candidate)
                && Files.isRegularFile(candidate.resolve(PORTABLE_MARKER_FILE))
                && isWritable(candidate);
    }

    /** 通过创建探针文件判断目录可写 */
    public static boolean isWritable(Path dir) {
        Path probe = dir.resolve(".write-probe");
        try {
            Files.writeString(probe, "1", StandardCharsets.UTF_8);
            return true;
        } catch (IOException e) {
            return false;
        } finally {
            try {
                Files.deleteIfExists(probe);
            } catch (IOException ignored) {
                // 清理失败不影响判断
            }
        }
    }

    private static String formatChoice(DataDirChoice choice) {
        return choice.mode().getValue() + "\n" + choice.path();
    }

    /**
     * 读取两行格式（模式 + 路径）的选择文件。
     *
     * <p>兼容早期只有一行路径的指针文件，按自定义目录处理。
     */
    private static DataDirChoice readChoiceFile(Path file) {
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            List<String> cleaned = new ArrayList<>();
            for (String line : lines) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty()) {
                    cleaned.add(trimmed);
                }
            }
            if (cleaned.isEmpty()) {
                return null;
            }
            if (cleaned.size() == 1) {
                return new DataDirChoice(DataDirModeEnum.CUSTOM,
                        Paths.get(cleaned.get(0)).toAbsolutePath().normalize());
            }
            DataDirModeEnum mode = DataDirModeEnum.fromValue(cleaned.get(0));
            return new DataDirChoice(mode, Paths.get(cleaned.get(1)).toAbsolutePath().normalize());
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 启动解析结果。
     *
     * @param root        最终数据根目录
     * @param mode        数据目录模式
     * @param portable    是否便携模式
     * @param warning     迁移失败等需要提示用户的信息，正常时为 null
     * @param migrated    本次启动是否执行了迁移
     * @param pendingPath 待生效请求的目标目录，没有时为 null
     */
    public record DataDirResolution(
            Path root,
            DataDirModeEnum mode,
            boolean portable,
            String warning,
            boolean migrated,
            String pendingPath) {
    }

    /**
     * 数据目录选择（指针与待生效请求共用）。
     *
     * @param mode 模式
     * @param path 目标根目录
     */
    public record DataDirChoice(DataDirModeEnum mode, Path path) {
    }
}
