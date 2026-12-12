package net.kick.bis.types.common;

/*
 * 文件职责：统一 L4D2 游戏根目录与 addons 目录之间的路径换算规则。
 * 所属层：通用类型层（l4d2_mod_tool-types）。
 * 关键依赖：Constants 中的目录名常量。
 * 数据流：配置读取 / 保存与接口响应转换时，通过本类从游戏根目录派生 addons、游戏主程序，或从旧 addons 配置反推游戏根目录。
 */

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;

/**
 * L4D2 游戏目录路径规则。
 *
 * <p>生命周期：工具类，禁止实例化。
 * 线程安全：无状态，静态方法可并发调用。
 *
 * <p>持有的可变状态：无。
 */
public final class GamePathSupport {

    private GamePathSupport() {
    }

    /**
     * 把输入路径规范化为绝对路径；空值或非法路径返回 null。
     *
     * @param path 原始路径
     * @return 绝对路径；无法解析时返回 null
     */
    public static Path toAbsolutePath(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        try {
            return Paths.get(path).toAbsolutePath().normalize();
        } catch (InvalidPathException e) {
            return null;
        }
    }

    /**
     * 从游戏根目录派生 addons 目录（只做路径拼接，不校验是否存在）。
     *
     * @param gameRoot 游戏根目录
     * @return {@code <gameRoot>/left4dead2/addons}
     */
    public static Path resolveAddons(Path gameRoot) {
        return gameRoot.resolve(Constants.LEFT4DEAD2_DIR).resolve(Constants.ADDONS_DIR).normalize();
    }

    /**
     * 从游戏根目录派生 addons 目录字符串；路径非法时返回 null。
     *
     * @param gameRoot 游戏根目录字符串
     * @return addons 绝对路径字符串；空值或非法路径返回 null
     */
    public static String resolveAddons(String gameRoot) {
        if (gameRoot == null || gameRoot.isBlank()) {
            return null;
        }
        try {
            return resolveAddons(Paths.get(gameRoot)).toString();
        } catch (InvalidPathException e) {
            return null;
        }
    }

    /**
     * 从游戏根目录派生游戏主程序路径（只做路径拼接，不校验是否存在）。
     *
     * @param gameRoot 游戏根目录
     * @return {@code <gameRoot>/left4dead2.exe}
     */
    public static Path resolveExecutable(Path gameRoot) {
        return gameRoot.resolve(Constants.L4D2_EXECUTABLE).normalize();
    }

    /**
     * 从游戏根目录派生游戏主程序路径字符串；路径非法时返回 null。
     *
     * @param gameRoot 游戏根目录字符串
     * @return 主程序绝对路径字符串；空值或非法路径返回 null
     */
    public static String resolveExecutable(String gameRoot) {
        if (gameRoot == null || gameRoot.isBlank()) {
            return null;
        }
        try {
            return resolveExecutable(Paths.get(gameRoot)).toString();
        } catch (InvalidPathException e) {
            return null;
        }
    }

    /**
     * 判断游戏根目录下的 left4dead2.exe 是否真实存在。
     *
     * @param gameRoot 游戏根目录字符串
     * @return 文件存在且为普通文件时返回 true
     */
    public static boolean executableExists(String gameRoot) {
        if (gameRoot == null || gameRoot.isBlank()) {
            return false;
        }
        try {
            return Files.isRegularFile(resolveExecutable(Paths.get(gameRoot)));
        } catch (InvalidPathException | SecurityException e) {
            return false;
        }
    }

    /**
     * 判断一个路径是否为真实存在的 Windows 启动文件。
     *
     * <p>启动页支持直接运行 .exe，也支持用 .bat 自定义启动脚本。
     *
     * @param path 文件路径
     * @return 扩展名为 .exe 或 .bat 且文件存在时返回 true
     */
    public static boolean isLaunchableFile(String path) {
        Path launcher = toAbsolutePath(path);
        if (launcher == null || launcher.getFileName() == null) {
            return false;
        }
        String fileName = launcher.getFileName().toString().toLowerCase(Locale.ROOT);
        boolean supported = fileName.endsWith(Constants.EXE_SUFFIX)
                || fileName.endsWith(FileTypeConstants.bat());
        if (!supported) {
            return false;
        }
        try {
            return Files.isRegularFile(launcher);
        } catch (SecurityException e) {
            return false;
        }
    }

    /**
     * 判断路径是否位于指定目录内（用于限制启动程序必须来自游戏根目录）。
     *
     * <p>Windows 路径不区分大小写；先按 Path 比较，失败后再按字符串前缀兜底。
     * 文件不存在时仍可判断，方便配置读取阶段保留“已选择但文件被删”的状态。
     *
     * @param directory 目录路径
     * @param candidate 待判断的文件路径
     * @return candidate 是 directory 的后代路径时返回 true
     */
    public static boolean isUnderDirectory(String directory, String candidate) {
        Path root = toAbsolutePath(directory);
        Path child = toAbsolutePath(candidate);
        if (root == null || child == null || root.equals(child)) {
            return false;
        }
        if (child.startsWith(root)) {
            return true;
        }
        String rootText = trimTrailingSeparator(root.toString());
        String childText = child.toString();
        if (childText.length() <= rootText.length()
                || !childText.regionMatches(true, 0, rootText, 0, rootText.length())) {
            return false;
        }
        char boundary = childText.charAt(rootText.length());
        return boundary == '\\' || boundary == '/';
    }

    /** 去掉路径末尾多余的分隔符；保留盘符根路径 */
    private static String trimTrailingSeparator(String path) {
        String result = path;
        while (result.length() > 3 && (result.endsWith("\\") || result.endsWith("/"))) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    /**
     * 从旧版 addons 配置反推游戏根目录。
     *
     * <p>只有 {@code <gameRoot>/left4dead2/addons} 结构才能反推；像
     * {@code E:\BaiduNetdiskDownload\addons} 这种自定义 addons 目录返回 null，
     * 继续按旧配置使用，避免把无关的上级目录误认成游戏根目录。
     *
     * @param addonsDir addons 目录字符串
     * @return 游戏根目录字符串；无法识别时返回 null
     */
    public static String deriveGameRoot(String addonsDir) {
        if (addonsDir == null || addonsDir.isBlank()) {
            return null;
        }
        try {
            Path addons = Paths.get(addonsDir).normalize();
            if (!sameName(addons, Constants.ADDONS_DIR)) {
                return null;
            }
            Path left4dead2 = addons.getParent();
            if (!sameName(left4dead2, Constants.LEFT4DEAD2_DIR)) {
                return null;
            }
            Path gameRoot = left4dead2.getParent();
            return gameRoot == null ? null : gameRoot.toString();
        } catch (InvalidPathException e) {
            return null;
        }
    }

    /** 判断路径末级目录名是否匹配，Windows 下不区分大小写 */
    private static boolean sameName(Path path, String name) {
        return path != null
                && path.getFileName() != null
                && path.getFileName().toString().equalsIgnoreCase(name);
    }
}
