package net.kick.bis.domain.workshop.service;

/*
 * 文件职责：扫描本地工坊 Mod，批量查询远端更新时间并回写 .meta。
 * 所属领域：workshop。
 * 数据流：ModManageService.listMods → 本地 .meta → WorkshopService.updateTimes → 比较时间 → 回写 .meta。
 */

import lombok.extern.slf4j.Slf4j;
import jakarta.annotation.PreDestroy;
import net.kick.bis.domain.cfgStore.model.valobj.Config;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.mod.model.entity.ModEntity;
import net.kick.bis.domain.mod.service.IModManageService;
import net.kick.bis.domain.workshop.model.valobj.WorkshopMeta;
import net.kick.bis.domain.workshop.model.valobj.WorkshopUpdateResult;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Mod 更新检测实现。
 *
 * <p>检测只标记「有更新」，不自动下载或覆盖本地 VPK；远端时间会写回 .meta，
 * 后续 Mod 列表扫描无需再联网即可显示更新状态。
 *
 * <p>生命周期：Spring 单例（@Service）。线程安全：running 为原子开关，后台任务单线程串行执行。
 */
@Slf4j
@Service
public class WorkshopUpdateService implements IWorkshopUpdateService {

    /** 自动检测周期：24 小时 */
    private static final long CHECK_INTERVAL_MILLIS = 24L * 60 * 60 * 1000;

    @Autowired
    private IConfigStore configStore;

    @Autowired
    private IModManageService modManageService;

    @Autowired
    private IWorkshopService workshopService;

    @Autowired
    private IWorkshopMetaService workshopMetaService;

    private final AtomicBoolean running = new AtomicBoolean(false);

    /** 后台检测串行执行，避免定时任务与手动按钮同时打上游 */
    private final ExecutorService checkPool = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "workshop-update-check");
        thread.setDaemon(true);
        return thread;
    });

    @Override
    public WorkshopUpdateResult check() {
        if (!running.compareAndSet(false, true)) {
            throw new IllegalStateException("更新检测正在进行，请稍后再试");
        }
        try {
            return doCheck();
        } finally {
            running.set(false);
        }
    }

    private WorkshopUpdateResult doCheck() {
        Config config = configStore.get();
        if (!Boolean.TRUE.equals(config.getWorkshopMetaEnabled())) {
            return WorkshopUpdateResult.builder()
                    .checked(false)
                    .message("工坊信息存储未开启，无法检测更新")
                    .build();
        }
        if (!Boolean.TRUE.equals(config.getWorkshopUpdateCheckEnabled())) {
            return WorkshopUpdateResult.builder()
                    .checked(false)
                    .message("Mod 更新检测未开启")
                    .build();
        }
        if (StringUtils.isBlank(config.getAddonDir())) {
            throw new IllegalStateException("尚未配置 addons 目录");
        }
        Path addonRoot;
        try {
            addonRoot = Path.of(config.getAddonDir());
        } catch (Exception e) {
            throw new IllegalStateException("addons 目录无效");
        }
        if (!Files.isDirectory(addonRoot)) {
            throw new IllegalStateException("addons 目录不存在：" + config.getAddonDir());
        }

        List<ModEntity> mods = modManageService.listMods(config.getAddonDir());
        Map<String, List<ModEntity>> byWorkshopId = new LinkedHashMap<>();
        for (ModEntity mod : mods) {
            WorkshopMeta meta = mod.getWorkshopMeta();
            if (meta == null || !isNumeric(meta.getWorkshopId())
                    || StringUtils.isBlank(meta.getDownloadedAt())) {
                continue;
            }
            byWorkshopId.computeIfAbsent(meta.getWorkshopId(), key -> new ArrayList<>()).add(mod);
        }

        long now = System.currentTimeMillis();
        int candidateCount = byWorkshopId.values().stream().mapToInt(List::size).sum();
        if (byWorkshopId.isEmpty()) {
            saveLastCheck(now);
            return WorkshopUpdateResult.builder()
                    .checked(true)
                    .checkedAt(Instant.ofEpochMilli(now).toString())
                    .checkedAtMillis(now)
                    .message("没有可检测的工坊 Mod")
                    .build();
        }

        // .meta 已记录过“远端时间晚于下载时间”的 Mod 不再请求上游，直接计入更新数
        int updateCount = 0;
        List<String> files = new ArrayList<>();
        Map<String, List<ModEntity>> pending = new LinkedHashMap<>();
        for (Map.Entry<String, List<ModEntity>> entry : byWorkshopId.entrySet()) {
            for (ModEntity mod : entry.getValue()) {
                if (workshopMetaService.isUpdateAvailable(mod.getWorkshopMeta())) {
                    updateCount++;
                    files.add(mod.getFileName());
                } else {
                    pending.computeIfAbsent(entry.getKey(), key -> new ArrayList<>()).add(mod);
                }
            }
        }

        if (pending.isEmpty()) {
            saveLastCheck(now);
            return WorkshopUpdateResult.builder()
                    .checked(true)
                    .checkedCount(candidateCount)
                    .updateCount(updateCount)
                    .files(files)
                    .checkedAt(Instant.ofEpochMilli(now).toString())
                    .checkedAtMillis(now)
                    .build();
        }

        Set<String> ids = new LinkedHashSet<>(pending.keySet());
        Map<String, Long> remoteTimes;
        try {
            remoteTimes = workshopService.updateTimes(new ArrayList<>(ids));
        } catch (Exception e) {
            log.warn("工坊批量查询更新时间失败: {}", e.getMessage(), e);
            return WorkshopUpdateResult.builder()
                    .checked(false)
                    .checkedCount(candidateCount)
                    .updateCount(updateCount)
                    .failedCount(candidateCount - updateCount)
                    .files(files)
                    .message("工坊接口请求失败，请稍后重试")
                    .build();
        }

        Set<String> unavailableIds = new LinkedHashSet<>();
        for (Map.Entry<String, List<ModEntity>> entry : pending.entrySet()) {
            Long remoteEpoch = remoteTimes.get(entry.getKey());
            if (remoteEpoch == null) {
                unavailableIds.add(entry.getKey());
                continue;
            }
            String remoteTime = Instant.ofEpochSecond(remoteEpoch).toString();
            for (ModEntity mod : entry.getValue()) {
                WorkshopMeta meta = mod.getWorkshopMeta();
                if (!isRemoteNewer(remoteEpoch, meta.getDownloadedAt())) {
                    continue;
                }
                updateCount++;
                files.add(mod.getFileName());
                if (isRemoteTimeNewer(remoteTime, meta.getTimeUpdated())) {
                    try {
                        workshopMetaService.updateTimeUpdated(Path.of(mod.getFilePath()), remoteTime);
                    } catch (Exception e) {
                        log.debug("回写工坊更新时间失败: {}", mod.getFilePath(), e);
                    }
                }
            }
        }

        saveLastCheck(now);
        String message = unavailableIds.isEmpty()
                ? null
                : unavailableIds.size() + " 个工坊项目已不可用，已跳过";
        return WorkshopUpdateResult.builder()
                .checked(true)
                .checkedCount(candidateCount)
                .updateCount(updateCount)
                .unavailableCount(unavailableIds.size())
                .files(files)
                .checkedAt(Instant.ofEpochMilli(now).toString())
                .checkedAtMillis(now)
                .message(message)
                .build();
    }

    @Override
    public void checkAsync() {
        if (running.get()) {
            return;
        }
        checkPool.submit(() -> {
            try {
                check();
            } catch (IllegalStateException e) {
                log.info("跳过工坊更新检测: {}", e.getMessage());
            } catch (Exception e) {
                log.warn("工坊更新检测失败", e);
            }
        });
    }

    @Override
    public void checkIfDue() {
        Config config = configStore.get();
        if (!Boolean.TRUE.equals(config.getWorkshopMetaEnabled())
                || !Boolean.TRUE.equals(config.getWorkshopUpdateCheckEnabled())) {
            return;
        }
        Long last = config.getWorkshopLastUpdateCheck();
        if (last != null && System.currentTimeMillis() - last < CHECK_INTERVAL_MILLIS) {
            return;
        }
        checkAsync();
    }

    private void saveLastCheck(long now) {
        Config update = new Config();
        update.setWorkshopLastUpdateCheck(now);
        configStore.save(update);
    }

    @PreDestroy
    public void shutdown() {
        checkPool.shutdownNow();
    }

    private boolean isRemoteNewer(long remoteEpoch, String downloadedAt) {
        try {
            return remoteEpoch > OffsetDateTime.parse(downloadedAt).toEpochSecond();
        } catch (Exception e) {
            return false;
        }
    }

    /** 只在远端时间比 .meta 里已有的 time_updated 更晚时回写，避免上游抖动把已知更新时间改旧 */
    private boolean isRemoteTimeNewer(String remoteTime, String existingTime) {
        if (StringUtils.isBlank(existingTime)) {
            return true;
        }
        try {
            return OffsetDateTime.parse(remoteTime).isAfter(OffsetDateTime.parse(existingTime));
        } catch (Exception e) {
            return true;
        }
    }

    private boolean isNumeric(String value) {
        if (StringUtils.isBlank(value)) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
