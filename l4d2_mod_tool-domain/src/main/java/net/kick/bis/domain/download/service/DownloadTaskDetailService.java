package net.kick.bis.domain.download.service;

/*
 * 文件职责：下载任务详情组装服务：任务快照 + 本地文件信息 + Mod 元数据 + 工坊信息。
 * 所属领域：download（公共下载管理模块）。
 * 关键依赖：IDownloadService（任务快照）、IModMetaRepository（mod_meta 缓存）、
 *          VpkParser / VpkDetailReader（缓存缺失时现场解析）、IWorkshopService（工坊预览图与标签）。
 * 数据来源/去向：download_task 表 → 磁盘文件 → mod_meta 表 / VPK → 工坊接口；只读，不写任何缓存。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.download.model.valobj.DownloadTask;
import net.kick.bis.domain.download.model.valobj.DownloadTaskDetail;
import net.kick.bis.domain.mod.adapter.repository.IModMetaRepository;
import net.kick.bis.domain.mod.model.valobj.ModMeta;
import net.kick.bis.domain.mod.model.valobj.ModMetaCache;
import net.kick.bis.domain.vpk.model.valobj.VpkDetail;
import net.kick.bis.domain.vpk.model.valobj.VpkSummary;
import net.kick.bis.domain.vpk.service.support.VpkDetailReader;
import net.kick.bis.domain.vpk.service.support.VpkParser;
import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailView;
import net.kick.bis.domain.workshop.model.valobj.WorkshopItem;
import net.kick.bis.domain.workshop.service.IWorkshopService;
import net.kick.bis.types.enums.DownloadSourceEnum;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * 下载任务详情组装。
 *
 * <p>解析优先级（与需求一致）：
 * <ol>
 *   <li>mod_meta 表已有该文件的解析结果 → 直接复用，不打开 VPK；</li>
 *   <li>缓存缺失或指纹对不上 → 现场解析磁盘 VPK（只读，不回写缓存，避免详情请求污染列表数据）；</li>
 *   <li>工坊来源 → 再查一次工坊详情拿预览图 / 标签；失败只降级。</li>
 * </ol>
 *
 * <p>生命周期：Spring 单例（@Service）。
 * <p>线程安全：无实例可变状态；工坊查询带网络 IO，可能较慢，调用方应接受秒级耗时。
 * <p>持有的可变状态：无。
 */
@Slf4j
@Service
public class DownloadTaskDetailService implements IDownloadTaskDetailService {

    @Autowired
    private IDownloadService downloadService;

    @Autowired
    private IModMetaRepository modMetaRepository;

    @Autowired
    private IWorkshopService workshopService;

    @Override
    public DownloadTaskDetail detail(String taskId) {
        DownloadTask task = downloadService.find(taskId);
        if (task == null) {
            throw new IllegalArgumentException("下载任务不存在：" + taskId);
        }
        List<String> sources = new ArrayList<>();
        Path file = resolveExistingFile(task.getFilePath());
        Long diskSize = null;
        Long diskModified = null;
        if (file != null) {
            try {
                diskSize = Files.size(file);
                diskModified = Files.getLastModifiedTime(file).toMillis();
            } catch (IOException e) {
                log.debug("读取下载文件信息失败: {}", file, e);
                file = null;
            }
        }

        // 1) 优先复用 mod_meta 缓存：文件名命中即可，详情只做展示，不校验指纹
        ModMeta meta = null;
        VpkDetail vpk = VpkDetail.EMPTY;
        if (file != null) {
            meta = readCachedMeta(task.getFilename());
            if (meta != null) {
                sources.add("mod_meta");
            }
            // 2) 缓存缺失或解析失败时现场解析（只读，不写缓存）
            if (meta == null || meta.isParseFailed()) {
                ModMeta parsed = parseFromDisk(file);
                if (parsed != null) {
                    meta = parsed;
                    if (!sources.contains("vpk")) sources.add("vpk");
                }
            }
            // 预览图 / 地图信息只能从 VPK 内部读取，缓存表里没有
            try {
                vpk = VpkDetailReader.read(file);
            } catch (Exception e) {
                log.debug("读取下载文件 VPK 详情失败: {}", file, e);
            }
        }

        // 3) 工坊来源：补预览图与标签
        String workshopUrl = null;
        List<String> previews = new ArrayList<>();
        List<String> workshopTags = new ArrayList<>();
        String previewImage = vpk.getPreviewImage();
        if (task.getSource() == DownloadSourceEnum.WORKSHOP && StringUtils.isNotBlank(task.getSourceId())) {
            workshopUrl = "https://steamcommunity.com/sharedfiles/filedetails/?id=" + task.getSourceId();
            try {
                WorkshopDetailView view = workshopService.detailView(task.getSourceId());
                if (view != null) {
                    if (view.getPreviews() != null) previews.addAll(view.getPreviews());
                    if (view.getTags() != null) workshopTags.addAll(view.getTags());
                    WorkshopItem main = view.getMain();
                    if (StringUtils.isBlank(previewImage) && main != null) {
                        previewImage = main.getPreviewUrl();
                    }
                    sources.add("workshop");
                }
            } catch (Exception e) {
                // 工坊信息属于增强内容，失败不影响本地元数据
                log.warn("查询工坊详情失败: {}", task.getSourceId(), e);
            }
        }

        return DownloadTaskDetail.builder()
                .task(task)
                .sources(sources)
                .fileExists(file != null)
                .diskSizeBytes(diskSize)
                .diskLastModified(diskModified)
                .metaAvailable(meta != null)
                .modTitle(meta == null ? "" : meta.getTitle())
                .author(meta == null ? "" : meta.getAuthor())
                .version(meta == null ? "" : meta.getVersion())
                .description(meta == null ? "" : meta.getDescription())
                .primaryTag(meta == null ? "" : meta.getPrimaryTag())
                .secondaryTags(meta == null ? new ArrayList<>() : new ArrayList<>(meta.getSecondaryTags()))
                .vpkVersion(meta == null ? 0 : meta.getVpkVersion())
                .fileCount(meta == null ? 0 : meta.getFileCount())
                .parseError(meta == null ? null : meta.getParseError())
                .previewImage(previewImage)
                .previews(previews)
                .workshopTags(workshopTags)
                .workshopUrl(workshopUrl)
                .build();
    }

    /** 任务记录中的路径可能已失效（文件被删 / 移动），只有确实存在时才返回 */
    private static Path resolveExistingFile(String filePath) {
        if (StringUtils.isBlank(filePath)) {
            return null;
        }
        Path path = Paths.get(filePath);
        return Files.isRegularFile(path) ? path : null;
    }

    /** 从 mod_meta 读取该文件的解析结果；未命中返回 null，损坏行按未命中处理 */
    private ModMeta readCachedMeta(String fileName) {
        if (StringUtils.isBlank(fileName)) {
            return null;
        }
        try {
            List<ModMetaCache> caches = modMetaRepository.findMeta(List.of(fileName.toLowerCase()));
            if (caches == null || caches.isEmpty()) {
                return null;
            }
            return caches.get(0).getMeta();
        } catch (Exception e) {
            log.debug("读取 mod_meta 缓存失败: {}", fileName, e);
            return null;
        }
    }

    /** 现场解析 VPK；失败返回 null，由调用方按「未解析」展示 */
    private ModMeta parseFromDisk(Path file) {
        try {
            long size = Files.size(file);
            long modified = Files.getLastModifiedTime(file).toMillis();
            VpkSummary summary = VpkParser.parse(file);
            return ModMeta.fromSummary(summary, size, modified);
        } catch (IOException e) {
            log.debug("解析下载文件 VPK 失败: {}", file, e);
            return ModMeta.parseFailed(0, 0, e.getMessage());
        }
    }
}
