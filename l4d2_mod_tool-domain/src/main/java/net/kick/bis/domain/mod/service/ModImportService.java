package net.kick.bis.domain.mod.service;

/*
 * 文件职责：把用户拖拽/选择的 .vpk、.zip 文件导入 addons 目录（复制，不移动）。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：仅 JDK（Files / ZipFile），不依赖 Spring。
 * 被谁调用：trigger 模块 ModController#importMods（手写 new，非 Spring Bean）。
 * 数据来源/去向：源文件来自本地磁盘；结果写入 addons 目录（含从 zip 解出的 .vpk），同名文件跳过不覆盖。
 * 结构说明：无状态服务，逐项处理且单项失败不影响其余项。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.mod.model.valobj.ModImportResult;
import net.kick.bis.types.common.Constants;
import net.kick.bis.types.common.FileTypeConstants;
import net.kick.bis.types.common.StrConstants;
import net.kick.bis.types.enums.ModImportStatusEnum;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Mod 导入服务：把拖拽/选择的文件导入 addons 目录
 *
 * 支持：.vpk 直接复制；.zip 解压提取其中所有 .vpk（7z/rar 需第三方库，后续按需引入）
 * 语义：复制不移动，源文件保留；同名跳过不覆盖
 *
 * <p>职责边界：只负责“搬运/解压”，不解析 VPK 内容，也不维护标签索引。
 * <p>生命周期：调用方手写 new（当前无 Spring 注册），无依赖注入。
 * <p>线程安全：无实例字段，可并发调用；但并发导入同名文件时存在 check-then-copy 竞争。
 * <p>可变状态：无。
 */
@Slf4j
@Service
public class ModImportService implements IModImportService{

    /**
     * 逐个导入给定路径的 .vpk/.zip，逐项返回结果，单项失败不影响其余。
     *
     * @param addonDir 目标 addons 目录（必须已存在）
     * @param sourcePaths 源文件绝对路径列表
     * @return 与入参一一对应的导入结果（imported / skipped / failed）
     * @throws IllegalArgumentException addons 目录不存在（方法签名保留 IOException 以兼容早期实现；
     *                                  当前逐项异常均被捕获并转为 failed 结果）
     * 副作用：在 addons 目录中创建文件；不删除、不移动源文件。
     */
    @Override
    public List<ModImportResult> importPaths(String addonDir, List<String> sourcePaths) {
        Path targetDir = Paths.get(addonDir);
        if (!Files.isDirectory(targetDir)) {
            throw new IllegalArgumentException("addons 目录无效：" + addonDir);
        }
        List<ModImportResult> results = new ArrayList<>();
        for (String sourcePath : sourcePaths) {
            results.add(importOne(targetDir, Paths.get(sourcePath)));
        }
        return results;
    }

    private ModImportResult importOne(Path targetDir, Path source) {
        String lowerName = baseNameOf(source).toLowerCase(Locale.ROOT);
        try {
            if (!Files.isRegularFile(source)) {
                return fail(source, "文件不存在");
            }
            if (lowerName.endsWith(FileTypeConstants.vpk())) {
                return importVpk(targetDir, source);
            }
            if (lowerName.endsWith(FileTypeConstants.zip())) {
                return importZip(targetDir, source);
            }
            return fail(source, "暂不支持的格式（当前支持 .vpk / .zip）");
        } catch (Exception e) {
            log.error("导入失败: {}", source, e);
            return fail(source, e.getMessage());
        }
    }

    private ModImportResult importVpk(Path targetDir, Path source) throws IOException {
        String fileName = baseNameOf(source);
        Path target = targetDir.resolve(fileName);
        if (Files.exists(target)) {
            return skip(source, fileName, "addons 中已存在同名文件");
        }
        Files.copy(source, target);
        log.info("导入 VPK: {} -> {}", source, target);
        return imported(source, fileName, "导入成功");
    }

    private ModImportResult importZip(Path targetDir, Path source) throws IOException {
        // zip 条目名编码：Windows 资源管理器压出的中文 zip 是 GBK 编码。
        // 先按 UTF-8 探测，条目名里出现 U+FFFD 替换字符说明解错了，改用 GBK 重读
        // TODO(重构): 同一个压缩包会被打开两次（本次探测编码 + extractVpks 再开一次），
        // 大包导入时 IO 翻倍；建议一次打开同时完成编码探测与解压，或直接依据 ZipEntry 的 UTF-8 标志位判断。
        Charset charset = StandardCharsets.UTF_8;
        if (hasReplacementChar(source, charset)) {
            charset = Charset.forName("GBK");
        }
        return extractVpks(targetDir, source, charset);
    }

    private boolean hasReplacementChar(Path zip, Charset charset) throws IOException {
        try (ZipFile zipFile = new ZipFile(zip.toFile(), charset)) {
            Enumeration<? extends ZipEntry> entries = zipFile.entries();
            while (entries.hasMoreElements()) {
                if (entries.nextElement().getName().indexOf('\uFFFD') >= 0) {
                    return true;
                }
            }
        }
        return false;
    }

    private ModImportResult extractVpks(Path targetDir, Path source, Charset charset) throws IOException {
        int imported = 0;
        int skipped = 0;
        String firstImported = null;
        try (ZipFile zipFile = new ZipFile(source.toFile(), charset)) {
            Enumeration<? extends ZipEntry> entries = zipFile.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                String entryName = entry.getName();
                if (!entryName.toLowerCase(Locale.ROOT).endsWith(FileTypeConstants.vpk())) {
                    continue;
                }
                // 只取 base name：既扁平化压缩包内的目录结构，也天然免疫 zip-slip 路径穿越攻击
                String fileName = baseNameOf(entryName);
                Path target = targetDir.resolve(fileName);
                if (Files.exists(target)) {
                    skipped++;
                    continue;
                }
                Files.copy(zipFile.getInputStream(entry), target);
                imported++;
                if (firstImported == null) {
                    firstImported = fileName;
                }
            }
        }
        if (imported == 0 && skipped == 0) {
            return skip(source, baseNameOf(source), "压缩包内没有 .vpk 文件");
        }
        String message = "从压缩包导入 " + imported + " 个 VPK" + (skipped > 0 ? "，跳过 " + skipped + " 个同名" : "");
        return imported(source, firstImported != null ? firstImported : baseNameOf(source), message);
    }

    /** 取文件名 base name（兼容 zip 条目里的 / 和 \ 分隔符） */
    private String baseNameOf(String pathLike) {
        int cut = Math.max(pathLike.lastIndexOf(StrConstants.SLASH), pathLike.lastIndexOf(StrConstants.BACKSLASH));
        return cut >= 0 ? pathLike.substring(cut + 1) : pathLike;
    }

    private String baseNameOf(Path path) {
        return path.getFileName() == null ? "" : path.getFileName().toString();
    }

    private ModImportResult imported(Path source, String fileName, String message) {
        return new ModImportResult(source.toString(), fileName, ModImportStatusEnum.IMPORTED, message);
    }

    private ModImportResult skip(Path source, String fileName, String message) {
        return new ModImportResult(source.toString(), fileName, ModImportStatusEnum.SKIPPED, message);
    }

    private ModImportResult fail(Path source, String message) {
        return new ModImportResult(source.toString(), baseNameOf(source), ModImportStatusEnum.FAILED, message);
    }
}
