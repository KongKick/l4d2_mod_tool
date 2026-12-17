package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：冲突文件预览/保存共用的 VPK 路径安全校验与内部路径归一化。
 * 所属层：领域层支撑工具（vpk.service.support），无状态。
 * 使用方：ConflictTextService、ConflictFileService。
 * 边界：只允许访问 addons 根目录及其 workshop 子目录下的 .vpk 文件，防止客户端传入任意路径读写磁盘。
 */

import net.kick.bis.types.enums.ModLocationEnum;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * 冲突文件操作路径校验工具。
 *
 * <p>生命周期：工具类，无实例状态；所有方法纯计算或只读文件系统元数据。
 */
public final class VpkPathGuard {

    private VpkPathGuard() {
    }

    /**
     * 校验 VPK 路径位于 addons 根目录或其 workshop 子目录，并返回规范化后的绝对路径。
     *
     * <p>用相对层级判断而不是字符串前缀，避免 addons-other/xxx.vpk 这类同前缀目录绕过；
     * workshop 子目录名大小写不敏感，兼容 Windows。
     *
     * @param addonDir addons 根目录
     * @param vpkPath  客户端传入的 VPK 绝对路径
     * @return 规范化后的 VPK 绝对路径
     * @throws IllegalArgumentException 路径越界、扩展名不是 .vpk 或文件不存在
     */
    public static Path requireAllowedVpk(Path addonDir, String vpkPath) {
        if (addonDir == null) {
            throw new IllegalArgumentException("addons 目录为空");
        }
        if (vpkPath == null || vpkPath.isBlank()) {
            throw new IllegalArgumentException("VPK 路径为空");
        }
        Path root = addonDir.toAbsolutePath().normalize();
        Path vpk = Path.of(vpkPath).toAbsolutePath().normalize();
        if (!vpk.startsWith(root)) {
            throw new IllegalArgumentException("只能访问 addons 目录内的 VPK");
        }
        Path relative = root.relativize(vpk);
        int depth = relative.getNameCount();
        boolean directChild = depth == 1;
        boolean workshopChild = depth == 2
                && relative.getName(0).toString().equalsIgnoreCase(ModLocationEnum.WORKSHOP.getValue());
        if (!directChild && !workshopChild) {
            throw new IllegalArgumentException("只能访问 addons 根目录或 workshop 下的 VPK");
        }
        if (!vpk.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".vpk")) {
            throw new IllegalArgumentException("只支持 .vpk 文件");
        }
        if (!Files.isRegularFile(vpk)) {
            throw new IllegalArgumentException("VPK 不存在：" + vpk);
        }
        return vpk;
    }

    /**
     * VPK 内部路径归一化：拒绝空路径、绝对路径与 ../ 越界，统一使用 /。
     *
     * @param filePath VPK 内部条目路径
     * @return 归一化后的内部路径
     * @throws IllegalArgumentException 路径为空或包含越界片段
     */
    public static String normalizeVirtualPath(String filePath) {
        if (filePath == null || filePath.isBlank()) {
            throw new IllegalArgumentException("文件路径为空");
        }
        String path = filePath.replace('\\', '/').trim();
        if (path.startsWith("/")) {
            throw new IllegalArgumentException("非法文件路径：" + filePath);
        }
        for (String segment : path.split("/")) {
            if (segment.equals("..")) {
                throw new IllegalArgumentException("非法文件路径：" + filePath);
            }
        }
        return path;
    }
}