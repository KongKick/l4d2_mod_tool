package net.kick.bis.domain.workshop.service;

/*
 * 文件职责：工坊 Mod 的 .meta 伴随文件读写实现。
 * 所属领域：workshop（创意工坊）。
 * 关键依赖：IConfigStore（开关）、IWorkshopService（下载后补全详情）、
 *          IWorkshopImageService（封面缓存）、PreviewImageCodec（缩放转码）、ObjectMapper（JSON）。
 * 数据流：下载完成 → 最小 .meta → 工坊详情补全 → 同名 .jpg 封面缓存；Mod 扫描 / 更新检测 → 读取 .meta。
 */

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.cfgStore.model.valobj.Config;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.vpk.service.support.PreviewImageCodec;
import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailView;
import net.kick.bis.domain.workshop.model.valobj.WorkshopImage;
import net.kick.bis.domain.workshop.model.valobj.WorkshopItem;
import net.kick.bis.domain.workshop.model.valobj.WorkshopMeta;
import net.kick.bis.types.common.FileTypeConstants;
import net.kick.bis.types.enums.DownloadSourceEnum;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 工坊 Mod 元数据服务。
 *
 * <p>`.meta` 与 VPK 同名同目录，随 Mod 启停、重命名、导出一起移动；
 * 写入采用单线程串行化，避免下载完成与工坊详情补全同时覆盖同一个文件。
 *
 * <p>生命周期：Spring 单例（@Service），构造时创建 1 个守护线程用于下载后的详情补全。
 * 线程安全：读写锁串行化 .meta 文件操作；ObjectMapper 本身线程安全。
 *
 * <p>持有的可变状态：{@link #ioLock} 与异步补全线程池。
 */
@Slf4j
@Service
public class WorkshopMetaService implements IWorkshopMetaService {

    private static final DateTimeFormatter RFC3339 = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    @Autowired
    private IConfigStore configStore;

    @Autowired
    private IWorkshopService workshopService;

    @Autowired
    private IWorkshopImageService workshopImageService;

    @Autowired
    private ObjectMapper objectMapper;

    private final Object ioLock = new Object();

    private final ExecutorService detailPool = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "workshop-meta-detail");
        thread.setDaemon(true);
        return thread;
    });

    @Override
    public boolean isMetaEnabled() {
        try {
            return !Boolean.FALSE.equals(configStore.get().getWorkshopMetaEnabled());
        } catch (Exception e) {
            log.warn("读取工坊信息存储开关失败，按关闭处理", e);
            return false;
        }
    }

    @Override
    public boolean isUpdateCheckEnabled() {
        try {
            Config config = configStore.get();
            return !Boolean.FALSE.equals(config.getWorkshopMetaEnabled())
                    && Boolean.TRUE.equals(config.getWorkshopUpdateCheckEnabled());
        } catch (Exception e) {
            log.warn("读取 Mod 更新检测开关失败，按关闭处理", e);
            return false;
        }
    }

    @Override
    public WorkshopMeta read(Path vpkPath) {
        if (vpkPath == null || !Files.isRegularFile(vpkPath)) {
            return null;
        }
        Path metaPath = metaPath(vpkPath);
        if (!Files.isRegularFile(metaPath)) {
            return null;
        }
        synchronized (ioLock) {
            try {
                WorkshopMeta meta = objectMapper.readValue(Files.readString(metaPath, StandardCharsets.UTF_8),
                        WorkshopMeta.class);
                return meta == null ? null : meta;
            } catch (Exception e) {
                log.debug("读取工坊 .meta 失败: {}", metaPath, e);
                return null;
            }
        }
    }

    @Override
    public boolean isUpdateAvailable(WorkshopMeta meta) {
        if (meta == null || StringUtils.isBlank(meta.getDownloadedAt())
                || StringUtils.isBlank(meta.getTimeUpdated())) {
            return false;
        }
        try {
            return OffsetDateTime.parse(meta.getTimeUpdated()).isAfter(OffsetDateTime.parse(meta.getDownloadedAt()));
        } catch (Exception e) {
            log.debug("解析工坊 .meta 时间失败: downloaded_at={}, time_updated={}",
                    meta.getDownloadedAt(), meta.getTimeUpdated());
            return false;
        }
    }

    @Override
    public void saveFromDownloadAsync(DownloadSourceEnum source, String workshopId, String fallbackTitle,
                                      String fileUrl, Path vpkPath) {
        if (source != DownloadSourceEnum.WORKSHOP || StringUtils.isBlank(workshopId)
                || vpkPath == null || !isMetaEnabled()) {
            return;
        }
        String id = workshopId.trim();
        String title = StringUtils.defaultIfBlank(fallbackTitle, id);
        detailPool.execute(() -> {
            try {
                WorkshopMeta minimal = saveMinimal(vpkPath, id, title, fileUrl);
                // 已有 .meta 可能带着上次详情接口的封面地址；即使详情接口失败也尝试缓存
                cachePreview(vpkPath, minimal == null ? null : minimal.getPreviewUrl());
                enrichFromDetail(vpkPath, id);
            } catch (Exception e) {
                log.warn("写入工坊 .meta 失败: {}", vpkPath, e);
            }
        });
    }

    @Override
    public boolean saveFromDetail(Path vpkPath, String workshopId, WorkshopDetailView detail) {
        if (!isMetaEnabled() || vpkPath == null || StringUtils.isBlank(workshopId) || detail == null) {
            return false;
        }
        WorkshopMeta existing = read(vpkPath);
        WorkshopItem main = detail.getMain();
        WorkshopMeta meta = WorkshopMeta.builder()
                .workshopId(workshopId.trim())
                .title(firstNonBlank(main == null ? null : main.getTitle(),
                        existing == null ? null : existing.getTitle()))
                .author(firstNonBlank(main == null ? null : main.getCreator(),
                        existing == null ? null : existing.getAuthor()))
                .description(firstNonBlank(main == null ? null : main.getDescription(),
                        existing == null ? null : existing.getDescription()))
                .previewUrl(firstPreview(detail.getPreviews(),
                        main == null ? null : main.getPreviewUrl(),
                        existing == null ? null : existing.getPreviewUrl()))
                .fileUrl(firstNonBlank(main == null ? null : main.getFileUrl(),
                        existing == null ? null : existing.getFileUrl()))
                .downloadedAt(existing == null ? null : existing.getDownloadedAt())
                .timeUpdated(timeUpdated(main, existing))
                .build();
        if (StringUtils.isBlank(meta.getDownloadedAt())) {
            meta.setDownloadedAt(now());
        }
        boolean written = write(vpkPath, meta);
        cachePreview(vpkPath, meta.getPreviewUrl());
        return written;
    }

    @Override
    public boolean updateTimeUpdated(Path vpkPath, String timeUpdated) {
        if (vpkPath == null || StringUtils.isBlank(timeUpdated)) {
            return false;
        }
        WorkshopMeta meta = read(vpkPath);
        if (meta == null) {
            return false;
        }
        meta.setTimeUpdated(timeUpdated);
        return write(vpkPath, meta);
    }

    /** 先写最小元数据，保证即使详情接口失败，更新检测仍有下载时间与工坊 ID */
    private WorkshopMeta saveMinimal(Path vpkPath, String workshopId, String title, String fileUrl) {
        WorkshopMeta existing = read(vpkPath);
        WorkshopMeta meta = WorkshopMeta.builder()
                .workshopId(workshopId)
                .title(firstNonBlank(title, existing == null ? null : existing.getTitle()))
                .author(existing == null ? null : existing.getAuthor())
                .description(existing == null ? null : existing.getDescription())
                .previewUrl(existing == null ? null : existing.getPreviewUrl())
                .fileUrl(firstNonBlank(fileUrl, existing == null ? null : existing.getFileUrl()))
                .downloadedAt(now())
                .timeUpdated(existing == null ? null : existing.getTimeUpdated())
                .build();
        write(vpkPath, meta);
        return meta;
    }

    /** 详情接口可用时补全标题、作者、描述、封面与远端更新时间；失败只保留最小元数据 */
    private void enrichFromDetail(Path vpkPath, String workshopId) {
        try {
            WorkshopDetailView detail = workshopService.detailView(workshopId);
            if (detail != null) {
                saveFromDetail(vpkPath, workshopId, detail);
            }
        } catch (Exception e) {
            log.debug("补全工坊详情失败，保留最小 .meta: {}", workshopId, e);
        }
    }

    /**
     * 下载工坊封面并落成 VPK 同名 .jpg。
     *
     * <p>只在没有同名预览图时写入，避免覆盖用户自己放置的封面；
     * 已有大图由 VpkDetailReader 在读取时缩放，不会被体积上限跳过。
     *
     * @param vpkPath    VPK 路径
     * @param previewUrl 工坊封面地址，可为空
     * 副作用：网络读取图片并写 sidecar 文件；失败只记日志，不影响 .meta
     */
    private void cachePreview(Path vpkPath, String previewUrl) {
        if (!isMetaEnabled() || vpkPath == null || StringUtils.isBlank(previewUrl)) {
            return;
        }
        try {
            if (hasSidecarPreview(vpkPath)) {
                return;
            }
            WorkshopImage image = workshopImageService.loadForCache(previewUrl);
            byte[] jpeg = PreviewImageCodec.toCacheJpeg(image == null ? null : image.getData());
            if (jpeg == null) {
                log.debug("工坊封面格式无法缓存: {}", previewUrl);
                return;
            }
            Path target = previewPath(vpkPath);
            synchronized (ioLock) {
                if (hasSidecarPreview(vpkPath)) {
                    return;
                }
                Files.write(target, jpeg, StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            }
            log.debug("已缓存工坊封面: {} -> {}", previewUrl, target);
        } catch (Exception e) {
            log.debug("缓存工坊封面失败: {} ({})", previewUrl, e.getMessage());
        }
    }

    /** 同名预览图存在时不再重复下载；扩展名与 VpkDetailReader 的读取顺序保持一致 */
    private static boolean hasSidecarPreview(Path vpkPath) {
        Path parent = vpkPath.getParent();
        if (parent == null) {
            return false;
        }
        String base = baseName(vpkPath);
        for (String extension : new String[]{
                FileTypeConstants.jpg(), FileTypeConstants.jpeg(),
                FileTypeConstants.png(), FileTypeConstants.gif()}) {
            if (Files.isRegularFile(parent.resolve(base + extension))) {
                return true;
            }
        }
        return false;
    }

    private static Path previewPath(Path vpkPath) {
        return vpkPath.resolveSibling(baseName(vpkPath) + FileTypeConstants.jpg());
    }

    private static String baseName(Path vpkPath) {
        String name = vpkPath.getFileName().toString();
        return name.toLowerCase().endsWith(FileTypeConstants.vpk())
                ? name.substring(0, name.length() - FileTypeConstants.vpk().length())
                : name;
    }

    private boolean write(Path vpkPath, WorkshopMeta meta) {
        Path metaPath = metaPath(vpkPath);
        synchronized (ioLock) {
            try {
                String json = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(meta);
                Files.writeString(metaPath, json, StandardCharsets.UTF_8);
                return true;
            } catch (Exception e) {
                log.warn("写入工坊 .meta 失败: {}", metaPath, e);
                return false;
            }
        }
    }

    private static Path metaPath(Path vpkPath) {
        return vpkPath.resolveSibling(baseName(vpkPath) + FileTypeConstants.meta());
    }

    private static String timeUpdated(WorkshopItem main, WorkshopMeta existing) {
        if (main != null && main.getTimeUpdated() != null && main.getTimeUpdated() > 0) {
            return OffsetDateTime.ofInstant(java.time.Instant.ofEpochSecond(main.getTimeUpdated()),
                    java.time.ZoneId.systemDefault()).format(RFC3339);
        }
        return existing == null ? null : existing.getTimeUpdated();
    }

    private static String firstPreview(List<String> previews, String mainPreview, String fallback) {
        if (previews != null) {
            for (String preview : previews) {
                if (StringUtils.isNotBlank(preview)) {
                    return preview;
                }
            }
        }
        return firstNonBlank(mainPreview, fallback);
    }

    private static String firstNonBlank(String first, String second) {
        return StringUtils.isNotBlank(first) ? first : second;
    }

    private static String now() {
        return OffsetDateTime.now().format(RFC3339);
    }

    @PreDestroy
    public void shutdown() {
        detailPool.shutdownNow();
    }
}
