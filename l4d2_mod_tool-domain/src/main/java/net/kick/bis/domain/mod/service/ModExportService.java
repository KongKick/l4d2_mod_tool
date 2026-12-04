package net.kick.bis.domain.mod.service;

/*
 * 文件职责：把选中的 Mod 打包导出为 ZIP，可选附带预览图/.meta、可选按 Mod 标题重命名条目。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：IModMetaRepository（取 mod_meta 中已解析的标题）。
 * 被谁调用：trigger 模块 ModController#exportZip。
 * 数据来源/去向：只读 addons 下的 VPK 与同名伴随文件，写入用户指定的 ZIP 路径。
 * 结构说明：无实例状态，逐文件处理，单项读取失败只跳过该项并记日志。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.mod.adapter.repository.IModMetaRepository;
import net.kick.bis.domain.mod.model.valobj.ModExportProgress;
import net.kick.bis.domain.mod.model.valobj.ModExportResult;
import net.kick.bis.domain.mod.model.valobj.ModMetaCache;
import net.kick.bis.domain.vpk.service.support.VpkParser;
import net.kick.bis.types.common.FileTypeConstants;
import net.kick.bis.types.enums.ModLocationEnum;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Mod 导出服务：把选中 VPK 打包为 ZIP。
 *
 * <p>ZIP 内条目默认沿用原文件名；开启 renameToTitle 时优先用 mod_meta 缓存里的标题，
 * 缓存未命中再解析一次 addoninfo，仍取不到则回退原文件名。重名自动追加 (n) 后缀。
 *
 * <p>生命周期：Spring 单例（@Service）。
 * <p>线程安全：无实例可变状态，方法内集合均为局部变量，可并发调用。
 * <p>持有的可变状态：无。
 */
@Slf4j
@Service
public class ModExportService implements IModExportService {

    @Autowired
    private IModMetaRepository modMetaRepository;

    @Autowired
    private IModExportEventPublisher eventPublisher;

    /** 预览图扩展名：源目录里同名图片只取第一张写入 ZIP */
    private static final String[] IMAGE_EXTENSIONS = {
            FileTypeConstants.jpg(),
            FileTypeConstants.jpeg(),
            FileTypeConstants.png(),
            FileTypeConstants.gif()
    };

    /**
     * {@inheritDoc}
     *
     * <p>实现说明：输出文件已存在时直接覆盖；单个 VPK 读取失败只记日志并计入未导出，
     * 不中断其余文件，最终以 exportedFiles 体现实际写入数量。
     */
    @Override
    public ModExportResult exportZip(String addonDir, List<String> fileNames, String outputPath,
                                     boolean includeExtra, boolean renameToTitle) throws IOException {
        Path root = Paths.get(addonDir);
        if (!Files.isDirectory(root)) {
            throw new IllegalArgumentException("addons 目录无效：" + addonDir);
        }
        if (fileNames == null || fileNames.isEmpty()) {
            throw new IllegalArgumentException("导出文件列表为空");
        }
        if (StringUtils.isBlank(outputPath)) {
            throw new IllegalArgumentException("导出路径为空");
        }
        Path zipPath = Paths.get(outputPath).toAbsolutePath();
        Path parent = zipPath.getParent();
        if (parent == null || !Files.isDirectory(parent)) {
            throw new IllegalArgumentException("导出目录不存在：" + outputPath);
        }

        Map<String, String> titles = renameToTitle ? loadTitles(fileNames) : Map.of();
        Set<String> usedBases = new HashSet<>();
        int exported = 0;
        int total = fileNames.size();
        long totalBytes = 0;
        publishProgress("preparing", "正在准备导出…", 0, total, 0, 0, null, null);

        long processedBytes = 0;
        try (OutputStream output = Files.newOutputStream(zipPath,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
             ZipOutputStream zip = new ZipOutputStream(output)) {
            for (String fileName : fileNames) {
                if (StringUtils.isBlank(fileName)) {
                    continue;
                }
                Path source;
                try {
                    source = locate(root, fileName);
                } catch (IOException | IllegalArgumentException e) {
                    log.warn("导出跳过 {}：{}", fileName, e.getMessage());
                    continue;
                }

                long sourceBytes = Files.size(source);
                totalBytes += sourceBytes;
                publishProgress("packing", "正在打包 " + fileName, exported, total,
                        processedBytes, totalBytes, fileName, null);

                String base = renameToTitle ? resolveExportName(source, titles.get(fileName.toLowerCase(Locale.ROOT))) : null;
                if (base == null) {
                    base = stripVpk(fileName);
                }
                String entryBase = uniqueBase(base, usedBases);
                if (!writeEntry(zip, source, entryBase + FileTypeConstants.vpk())) {
                    continue;
                }
                if (includeExtra) {
                    copySidecars(zip, source, entryBase);
                }
                exported++;
                processedBytes += sourceBytes;
                publishProgress("packing", "已打包 " + exported + " / " + total + " 个 Mod", exported, total,
                        processedBytes, totalBytes, fileName, null);
            }
        } catch (IOException e) {
            publishProgress("failed", "导出失败：" + e.getMessage(), exported, total,
                    processedBytes, totalBytes, null, e.getMessage());
            throw e;
        }
        publishProgress("done", "导出完成", exported, total, processedBytes, totalBytes, null, null);
        log.info("Mod 导出完成: {} 个文件 -> {}", exported, zipPath);
        return new ModExportResult(zipPath.toString(), fileNames.size(), exported);
    }

    /** 组装并广播一条导出进度：总数未知时按已处理字节估算百分比 */
    private void publishProgress(String stage, String message, int current, int total,
                                 long processedBytes, long totalBytes, String currentFile, String error) {
        ModExportProgress progress = new ModExportProgress();
        progress.setStage(stage);
        progress.setMessage(message);
        progress.setCurrent(current);
        progress.setTotal(total);
        progress.setProcessedBytes(processedBytes);
        progress.setTotalBytes(totalBytes);
        progress.setCurrentFile(currentFile);
        progress.setError(error);
        if ("done".equals(stage)) {
            progress.setPercent(100);
        } else if ("preparing".equals(stage)) {
            progress.setPercent(0);
        } else if (total > 0) {
            progress.setPercent(Math.min(99, (int) Math.round(current * 100.0 / total)));
        } else {
            progress.setPercent(0);
        }
        eventPublisher.publish(progress);
    }

    /** 批量取标题：mod_meta 缓存命中即可，未命中留空由调用方回退原文件名；键为小写文件名 */
    private Map<String, String> loadTitles(List<String> fileNames) {
        List<String> keys = new ArrayList<>(fileNames.size());
        for (String fileName : fileNames) {
            if (StringUtils.isNotBlank(fileName)) {
                keys.add(fileName.toLowerCase(Locale.ROOT));
            }
        }
        Map<String, String> titles = new HashMap<>();
        try {
            for (ModMetaCache cache : modMetaRepository.findMeta(keys)) {
                if (cache.getMeta() != null && StringUtils.isNotBlank(cache.getMeta().getTitle())) {
                    titles.put(cache.getCacheKey(), cache.getMeta().getTitle());
                }
            }
        } catch (Exception e) {
            // 缓存不可用不影响导出，最多退回原文件名
            log.warn("读取 Mod 标题缓存失败，导出将使用原文件名", e);
        }
        return titles;
    }

    /**
     * 解析导出用文件名（不含扩展名）。
     *
     * <p>优先缓存标题，其次在本次导出中解析 addoninfo，最后返回 null 让调用方用原文件名。
     */
    private String resolveExportName(Path source, String cachedTitle) {
        String cleaned = sanitize(cachedTitle);
        if (StringUtils.isNotBlank(cleaned)) {
            return cleaned;
        }
        try {
            cleaned = sanitize(VpkParser.index(source).title());
            if (StringUtils.isNotBlank(cleaned)) {
                return cleaned;
            }
        } catch (Exception e) {
            log.warn("解析 Mod 标题失败: {}", source, e);
        }
        return null;
    }

    /** 替换 Windows 文件名非法字符并去掉首尾空白与点；清理后为空返回空串 */
    private static String sanitize(String name) {
        if (StringUtils.isBlank(name)) {
            return "";
        }
        StringBuilder builder = new StringBuilder(name.length());
        for (char ch : name.toCharArray()) {
            if (ch < 0x20) {
                builder.append('_');
                continue;
            }
            switch (ch) {
                case '\\', '/', ':', '*', '?', '"', '<', '>', '|' -> builder.append('_');
                default -> builder.append(ch);
            }
        }
        return builder.toString().trim().replaceAll("^\\.+|\\.+$", "");
    }

    /**
     * ZIP 内条目去重：首次出现直接用原名，之后依次追加 (1)、(2)…
     *
     * @param base      期望的基础名（不含扩展名）
     * @param usedBases 已占用的基础名集合，会被本方法写入
     * @return 未被占用的基础名
     */
    private static String uniqueBase(String base, Set<String> usedBases) {
        if (usedBases.add(base)) {
            return base;
        }
        for (int index = 1; ; index++) {
            String candidate = base + " (" + index + ")";
            if (usedBases.add(candidate)) {
                return candidate;
            }
        }
    }

    /** 写入单个文件到 ZIP；源文件读取失败返回 false 并记日志 */
    private boolean writeEntry(ZipOutputStream zip, Path source, String entryName) {
        try {
            zip.putNextEntry(new ZipEntry(entryName));
            Files.copy(source, zip);
            zip.closeEntry();
            return true;
        } catch (IOException e) {
            log.warn("写入 ZIP 条目失败: {} -> {}", source, entryName, e);
            return false;
        }
    }

    /** 写入同名伴随文件：预览图只取第一个存在的扩展名，.meta 单独写入 */
    private void copySidecars(ZipOutputStream zip, Path source, String entryBase) {
        String sourceBase = stripVpk(source.getFileName().toString());
        for (String ext : IMAGE_EXTENSIONS) {
            Path image = source.resolveSibling(sourceBase + ext);
            if (Files.isRegularFile(image)) {
                writeEntry(zip, image, entryBase + ext);
                break;
            }
        }
        Path meta = source.resolveSibling(sourceBase + FileTypeConstants.meta());
        if (Files.isRegularFile(meta)) {
            writeEntry(zip, meta, entryBase + FileTypeConstants.meta());
        }
    }

    /** 去掉 .vpk 扩展名（不区分大小写），保留原始大小写 */
    private static String stripVpk(String fileName) {
        return fileName.toLowerCase(Locale.ROOT).endsWith(FileTypeConstants.vpk())
                ? fileName.substring(0, fileName.length() - FileTypeConstants.vpk().length())
                : fileName;
    }

    /** 依次在根目录、disabled、workshop 中定位 VPK；找不到抛 IOException */
    private static Path locate(Path root, String fileName) throws IOException {
        if (fileName.contains("\\") || fileName.contains("/") || fileName.contains("..")) {
            throw new IllegalArgumentException("非法文件名：" + fileName);
        }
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
        throw new IOException("文件不存在：" + fileName);
    }
}
