package net.kick.bis.domain.mod.service;

/*
 * 文件职责：按文件名定位单个 Mod，组装「列表字段 + 预览图 + 地图信息」的详情结果。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：VpkParser（标签与 addoninfo）、VpkDetailReader（预览图/地图章节）、ModEntity / ModMeta / ModDetail。
 * 被谁调用：trigger 层 ModController#detail，由 Converter 映射为 ModDetailResponseDTO。
 * 数据来源/去向：addons 根目录 / disabled / workshop 三处磁盘文件，只读不写。
 * 结构说明：无实例状态；不写 mod_meta 缓存，详情请求每次按需解析单个文件。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.mod.model.entity.ModEntity;
import net.kick.bis.domain.mod.model.valobj.ModDetail;
import net.kick.bis.domain.mod.model.valobj.ModMeta;
import net.kick.bis.domain.vpk.model.valobj.VpkDetail;
import net.kick.bis.domain.vpk.model.valobj.VpkSummary;
import net.kick.bis.domain.vpk.service.support.VpkDetailReader;
import net.kick.bis.domain.vpk.service.support.VpkParser;
import net.kick.bis.domain.workshop.model.valobj.WorkshopMeta;
import net.kick.bis.domain.workshop.service.IWorkshopMetaService;
import net.kick.bis.types.enums.ModLocationEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Mod 详情查询服务。
 *
 * <p>职责边界：只做「定位文件 + 解析 VPK」；自定义标签覆盖由 trigger 层 Converter 按标签索引处理，
 * 与列表接口保持同一口径。
 * <p>生命周期：Spring 单例（@Service），依赖 VPK 静态解析工具与工坊 .meta 服务。
 * <p>线程安全：无实例可变状态，可并发处理多个详情请求。
 * <p>可变状态：无。
 */
@Slf4j
@Service
public class ModDetailService implements IModDetailService {

    @Autowired
    private IWorkshopMetaService workshopMetaService;

    @Override
    public ModDetail detail(String addonDir, String fileName) {
        requireSafeFileName(fileName);
        Path root = Paths.get(addonDir);
        if (!Files.isDirectory(root)) {
            throw new IllegalArgumentException("addons 目录无效：" + addonDir);
        }
        Path filePath = locate(root, fileName);
        ModLocationEnum location = resolveLocation(root, filePath);

        ModEntity mod = new ModEntity(fileName, filePath.toAbsolutePath().toString(), location);

        VpkDetail vpk = VpkDetail.EMPTY;
        try {
            long size = Files.size(filePath);
            long lastModified = Files.getLastModifiedTime(filePath).toMillis();
            mod.updateFileStats(size, lastModified);
            VpkSummary summary = VpkParser.parse(filePath);
            mod.attachMeta(ModMeta.fromSummary(summary, size, lastModified));
            vpk = VpkDetailReader.read(filePath);
            // 工坊文件名就是作品 ID：addoninfo 没写链接时补一个 Steam 工坊地址
            if (vpk.getWorkshopUrl() == null && location == ModLocationEnum.WORKSHOP) {
                String derived = deriveWorkshopUrl(fileName);
                if (derived != null) {
                    vpk = new VpkDetail(vpk.getPreviewImage(), vpk.isPreviewAvailable(),
                            vpk.getCampaign(), vpk.getChapters(), derived);
                }
            }
        } catch (IOException e) {
            // 文件损坏不应让详情接口整体失败：保留文件基础信息，解析字段按“解析失败”返回
            log.warn("读取 Mod 详情失败: {}", filePath, e);
            mod.attachMeta(ModMeta.parseFailed(mod.getFileSize(), mod.getLastModified(), e.getMessage()));
        }
        attachWorkshopMeta(mod, filePath);
        return new ModDetail(mod, vpk);
    }

    @Override
    public byte[] preview(String addonDir, String fileName) {
        requireSafeFileName(fileName);
        Path root = Paths.get(addonDir);
        if (!Files.isDirectory(root)) {
            throw new IllegalArgumentException("addons 目录无效：" + addonDir);
        }
        Path filePath = locate(root, fileName);
        try {
            return VpkDetailReader.readPreviewBytes(filePath);
        } catch (IOException e) {
            throw new IllegalArgumentException("读取预览图失败：" + fileName, e);
        }
    }

    /** 详情页同样读取 .meta，保证标题/作者与更新标记和列表一致 */
    private void attachWorkshopMeta(ModEntity mod, Path filePath) {
        try {
            WorkshopMeta meta = workshopMetaService.read(filePath);
            if (meta == null) {
                return;
            }
            if (!workshopMetaService.isMetaEnabled()) {
                mod.attachWorkshopIdentity(meta);
                return;
            }
            boolean hasUpdate = workshopMetaService.isUpdateCheckEnabled()
                    && workshopMetaService.isUpdateAvailable(meta);
            mod.attachWorkshopMeta(meta, hasUpdate);
        } catch (Exception e) {
            log.debug("详情读取工坊 .meta 失败: {}", filePath, e);
        }
    }

    /** 工坊文件名即作品 ID（<id>.vpk）；无法识别时返回 null */
    private static String deriveWorkshopUrl(String fileName) {
        int dot = fileName.lastIndexOf('.');
        String id = dot > 0 ? fileName.substring(0, dot) : fileName;
        if (!id.matches("\\d{5,20}")) {
            return null;
        }
        return "https://steamcommunity.com/sharedfiles/filedetails/?id=" + id;
    }

    /** 文件名只允许 base name，避免通过 ../ 或分隔符访问 addons 目录之外的文件 */
    private static void requireSafeFileName(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("文件名为空");
        }
        if (fileName.contains("/") || fileName.contains("\\") || fileName.contains("..")) {
            throw new IllegalArgumentException("非法文件名：" + fileName);
        }
    }

    /** 依次在根目录、disabled、workshop 中查找；找不到时抛 IllegalArgumentException */
    private static Path locate(Path root, String fileName) {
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

    /** 根据文件所在父目录判定位置；不在 disabled/workshop 子目录时视为根目录 */
    private static ModLocationEnum resolveLocation(Path root, Path filePath) {
        Path parent = filePath.getParent();
        if (root.resolve(ModLocationEnum.DISABLED.getValue()).equals(parent)) {
            return ModLocationEnum.DISABLED;
        }
        if (root.resolve(ModLocationEnum.WORKSHOP.getValue()).equals(parent)) {
            return ModLocationEnum.WORKSHOP;
        }
        return ModLocationEnum.ROOT;
    }
}
