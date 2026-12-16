package net.kick.bis.domain.mod.service.support;

/*
 * 文件职责：把 Mod 文件名安全地解析到 addons 根目录、disabled 或 workshop 中的真实路径。
 * 所属领域：mod。
 * 关键依赖：ModLocationEnum 的目录约定。
 * 边界：只接受单个文件名，不接受相对/绝对路径；不读取文件内容。
 */

import net.kick.bis.types.enums.ModLocationEnum;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Mod 文件定位器。
 *
 * <p>生命周期：静态工具类，禁止实例化。
 * 线程安全：只使用局部变量，可并发调用。
 */
public final class ModFileLocator {

    private ModFileLocator() {
    }

    /**
     * 校验文件名只包含 base name，避免通过 ../ 或分隔符访问 addons 目录之外的文件。
     *
     * @param fileName 前端传入的 Mod 文件名
     * @throws IllegalArgumentException 文件名为空或包含路径分隔符/.. 时抛出
     */
    public static void requireSafeFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("文件名为空");
        }
        if (fileName.contains("/") || fileName.contains("\\") || fileName.contains("..")) {
            throw new IllegalArgumentException("非法文件名：" + fileName);
        }
    }

    /**
     * 依次在根目录、disabled、workshop 中查找。
     *
     * @param root     addons 根目录
     * @param fileName Mod 文件名（必须已通过 {@link #requireSafeFileName(String)}）
     * @return 真实文件路径
     * @throws IllegalArgumentException 三个位置都不存在时抛出
     */
    public static Path locate(Path root, String fileName) {
        Path direct = root.resolve(fileName);
        if (Files.isRegularFile(direct)) {
            return direct;
        }
        Path disabled = root.resolve(ModLocationEnum.DISABLED.getValue()).resolve(fileName);
        if (Files.isRegularFile(disabled)) {
            return disabled;
        }
        Path workshop = root.resolve(ModLocationEnum.WORKSHOP.getValue()).resolve(fileName);
        if (Files.isRegularFile(workshop)) {
            return workshop;
        }
        throw new IllegalArgumentException("Mod 不存在：" + fileName);
    }
}