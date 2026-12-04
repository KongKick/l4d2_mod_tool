package net.kick.bis.domain.maintenance.service;

/*
 * 文件职责：数据清理实现：汇总各类残留、按类别执行清理。
 * 所属领域：maintenance。
 * 关键依赖：IMaintenanceRepository（数据库逻辑删除行与 VACUUM）、
 *          IMaintenanceFilePort（下载临时目录与快照临时目录）、IRecycleBinService（回收站）。
 * 数据流：scan 汇总 → 前端勾选 → clean 逐类执行 → 返回释放量。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.maintenance.adapter.repository.IMaintenanceFilePort;
import net.kick.bis.domain.maintenance.adapter.repository.IMaintenanceRepository;
import net.kick.bis.domain.maintenance.model.valobj.DirStat;
import net.kick.bis.domain.maintenance.model.valobj.MaintenanceCategory;
import net.kick.bis.domain.maintenance.model.valobj.MaintenanceCleanResult;
import net.kick.bis.domain.maintenance.model.valobj.MaintenanceScanResult;
import net.kick.bis.domain.recycle.model.valobj.RecycleItemSummary;
import net.kick.bis.domain.recycle.service.IRecycleBinService;
import net.kick.bis.types.enums.MaintenanceCategoryEnum;
import net.kick.bis.types.enums.RecycleKindEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 数据目录清理实现。
 *
 * <p>清理范围严格限定在「确定无用」的残留：
 * 逻辑删除的库行、下载临时文件、快照临时目录、回收站条目。
 * 正常使用的数据（正式快照、启用中的 Mod、活跃下载）一律不碰。
 *
 * <p>生命周期：Spring 单例（@Service），无内存状态。
 * 线程安全：无共享可变状态；并发清理由前端按钮置忙 + 各类操作的幂等性兜底
 * （重复清除逻辑删除行删除 0 行，重复删除临时文件抛出的异常被吞掉）。
 */
@Slf4j
@Service
public class MaintenanceService implements IMaintenanceService {

    /** 每类最多回显几个条目名，够用户认出是什么即可 */
    private static final int SAMPLE_LIMIT = 3;

    @Autowired
    private IMaintenanceRepository maintenanceRepository;

    @Autowired
    private IMaintenanceFilePort maintenanceFilePort;

    @Autowired
    private IRecycleBinService recycleBinService;

    @Override
    public MaintenanceScanResult scan() {
        List<MaintenanceCategory> categories = new ArrayList<>();

        // 1) 数据库逻辑删除行：不占额外磁盘（文件大小要在 VACUUM 后才降），所以 bytes 记为 0
        Map<String, Long> deletedRows = maintenanceRepository.countLogicalDeletedByTable();
        long deletedCount = deletedRows.values().stream().mapToLong(Long::longValue).sum();
        List<String> deletedSamples = new ArrayList<>();
        deletedRows.entrySet().stream()
                .filter(entry -> entry.getValue() > 0)
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder()))
                .limit(SAMPLE_LIMIT)
                .forEach(entry -> deletedSamples.add(entry.getKey() + " · " + entry.getValue() + " 行"));
        categories.add(MaintenanceCategory.builder()
                .key(MaintenanceCategoryEnum.DB_LOGICAL_DELETED.getValue())
                .label(MaintenanceCategoryEnum.DB_LOGICAL_DELETED.getDesc())
                .description("各业务表里被逻辑删除的历史行（标签、解析缓存、下载记录、快照与回收站索引）。"
                        + "物理清除后会压缩数据库，文件才会真正变小。")
                .count(deletedCount)
                .bytes(0L)
                .cleanable(deletedCount > 0)
                .samples(deletedSamples)
                .build());

        // 2) 下载临时文件
        DirStat downloadTemp = maintenanceFilePort.scanDownloadTemp();
        categories.add(MaintenanceCategory.builder()
                .key(MaintenanceCategoryEnum.DOWNLOAD_TEMP.getValue())
                .label(MaintenanceCategoryEnum.DOWNLOAD_TEMP.getDesc())
                .description("下载中途失败或被中断留下的 .part 半成品，正常完成的任务不会残留。")
                .count(downloadTemp.getCount())
                .bytes(downloadTemp.getBytes())
                .cleanable(downloadTemp.getCount() > 0)
                .samples(List.of())
                .build());

        // 3) 快照临时目录：创建或恢复快照时异常退出才会留下
        DirStat snapshotTemp = maintenanceFilePort.scanSnapshotTemp();
        categories.add(MaintenanceCategory.builder()
                .key(MaintenanceCategoryEnum.SNAPSHOT_TEMP.getValue())
                .label(MaintenanceCategoryEnum.SNAPSHOT_TEMP.getDesc())
                .description("快照创建或恢复中途异常退出留下的临时目录（.creating- / .staging- / .restore-backup-），"
                        + "不影响正式快照。")
                .count(snapshotTemp.getCount())
                .bytes(snapshotTemp.getBytes())
                .cleanable(snapshotTemp.getCount() > 0)
                .samples(List.of())
                .build());

        // 4) 回收站条目：默认不勾选，需用户明确选择（彻底删除不可恢复）
        List<RecycleItemSummary> recycleItems = recycleBinService.list(RecycleKindEnum.MOD);
        List<RecycleItemSummary> snapshots = recycleBinService.list(RecycleKindEnum.SNAPSHOT);
        List<RecycleItemSummary> allRecycle = new ArrayList<>(recycleItems);
        allRecycle.addAll(snapshots);
        long recycleBytes = allRecycle.stream().mapToLong(RecycleItemSummary::getSizeBytes).sum();
        List<String> recycleSamples = allRecycle.stream()
                .limit(SAMPLE_LIMIT)
                .map(RecycleItemSummary::getTitle)
                .toList();
        categories.add(MaintenanceCategory.builder()
                .key(MaintenanceCategoryEnum.RECYCLE_BIN.getValue())
                .label(MaintenanceCategoryEnum.RECYCLE_BIN.getDesc())
                .description("回收站中的条目。清理即彻底删除，之后无法恢复；想恢复请到「回收站」页操作。")
                .count(allRecycle.size())
                .bytes(recycleBytes)
                .cleanable(allRecycle.size() > 0)
                .samples(recycleSamples)
                .build());

        long totalBytes = categories.stream().mapToLong(MaintenanceCategory::getBytes).sum();
        long totalCount = categories.stream().mapToLong(MaintenanceCategory::getCount).sum();
        return MaintenanceScanResult.builder()
                .categories(categories)
                .totalBytes(totalBytes)
                .totalCount(totalCount)
                .build();
    }

    @Override
    public MaintenanceCleanResult clean(List<String> categories) {
        Set<MaintenanceCategoryEnum> targets = EnumSet.noneOf(MaintenanceCategoryEnum.class);
        if (categories != null) {
            for (String value : categories) {
                MaintenanceCategoryEnum category = MaintenanceCategoryEnum.fromValue(value);
                if (category != null) {
                    targets.add(category);
                }
            }
        }
        List<String> cleaned = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        long removed = 0L;
        long freed = 0L;

        if (targets.contains(MaintenanceCategoryEnum.DB_LOGICAL_DELETED)) {
            try {
                long before = maintenanceRepository.databaseBytes();
                int rows = maintenanceRepository.purgeLogicalDeleted();
                maintenanceRepository.compact();
                long after = maintenanceRepository.databaseBytes();
                removed += rows;
                // 压缩后的差值才是真正释放的空间；取不到大小时按 0 计
                if (before > after) {
                    freed += before - after;
                }
                cleaned.add(MaintenanceCategoryEnum.DB_LOGICAL_DELETED.getValue());
            } catch (Exception e) {
                log.warn("清除数据库逻辑删除行失败", e);
                failures.add("数据库冗余记录：" + describe(e));
            }
        }

        if (targets.contains(MaintenanceCategoryEnum.DOWNLOAD_TEMP)) {
            try {
                DirStat before = maintenanceFilePort.scanDownloadTemp();
                int count = maintenanceFilePort.cleanDownloadTemp();
                if (count > 0) {
                    removed += count;
                    freed += before.getBytes();
                    cleaned.add(MaintenanceCategoryEnum.DOWNLOAD_TEMP.getValue());
                }
            } catch (Exception e) {
                log.warn("清理下载临时文件失败", e);
                failures.add("下载临时文件：" + describe(e));
            }
        }

        if (targets.contains(MaintenanceCategoryEnum.SNAPSHOT_TEMP)) {
            try {
                DirStat before = maintenanceFilePort.scanSnapshotTemp();
                int count = maintenanceFilePort.cleanSnapshotTemp();
                if (count > 0) {
                    removed += count;
                    freed += before.getBytes();
                    cleaned.add(MaintenanceCategoryEnum.SNAPSHOT_TEMP.getValue());
                }
            } catch (Exception e) {
                log.warn("清理快照临时目录失败", e);
                failures.add("快照临时目录：" + describe(e));
            }
        }

        if (targets.contains(MaintenanceCategoryEnum.RECYCLE_BIN)) {
            try {
                List<RecycleItemSummary> items = new ArrayList<>(recycleBinService.list(null));
                if (!items.isEmpty()) {
                    long bytes = items.stream()
                            .mapToLong(RecycleItemSummary::getSizeBytes)
                            .sum();
                    List<String> ids = items.stream().map(RecycleItemSummary::getId).toList();
                    int count = recycleBinService.purge(ids);
                    removed += count;
                    freed += bytes;
                    cleaned.add(MaintenanceCategoryEnum.RECYCLE_BIN.getValue());
                }
            } catch (IOException e) {
                log.warn("清空回收站失败", e);
                failures.add("回收站条目：" + describe(e));
            } catch (Exception e) {
                log.warn("清空回收站失败", e);
                failures.add("回收站条目：" + describe(e));
            }
        }

        return MaintenanceCleanResult.builder()
                .removedCount(removed)
                .freedBytes(freed)
                .cleanedCategories(cleaned)
                .failures(failures)
                .build();
    }

    /** 异常描述：优先 message，取不到时退化为类型名 */
    private String describe(Exception e) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
    }
}
