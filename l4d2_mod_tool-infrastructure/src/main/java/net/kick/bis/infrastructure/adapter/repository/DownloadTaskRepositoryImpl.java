package net.kick.bis.infrastructure.adapter.repository;

/*
 * 文件职责：通用下载任务仓储的 SQLite 实现。
 * 所属层：infrastructure 适配器层，实现 domain.download 的 IDownloadTaskRepository。
 * 关键依赖：DownloadTaskMapper（download_task 表）。
 * 数据来源/去向：domain 的 DownloadRecord ↔ PO；整表读按创建时间毫秒升序。
 */

import net.kick.bis.domain.download.adapter.repository.IDownloadTaskRepository;
import net.kick.bis.domain.download.model.valobj.DownloadRecord;
import net.kick.bis.infrastructure.dao.mapper.DownloadTaskMapper;
import net.kick.bis.infrastructure.dao.po.DownloadTaskPO;
import net.kick.bis.types.enums.DownloadSourceEnum;
import net.kick.bis.types.enums.DownloadTaskStatusEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 通用下载任务仓储的 SQLite 实现。
 *
 * <p>PO 与领域记录之间的转换集中在本类；枚举在库中存 value 字符串，
 * 读回时未知值分别回退为 OTHER / FAILED，避免旧数据导致列表报错。
 */
@Component
public class DownloadTaskRepositoryImpl implements IDownloadTaskRepository {

    @Autowired
    private DownloadTaskMapper downloadTaskMapper;

    @Override
    public void save(DownloadRecord record) {
        LocalDateTime now = LocalDateTime.now();
        downloadTaskMapper.upsert(DownloadTaskPO.builder()
                .id(record.getId())
                .source(record.getSource() == null ? null : record.getSource().getValue())
                .sourceId(record.getSourceId())
                .title(record.getTitle())
                .fileUrl(record.getFileUrl())
                .filename(record.getFilename())
                .saveDir(record.getSaveDir())
                .filePath(record.getFilePath())
                .fileLastModified(record.getFileLastModified())
                .expectedSize(record.getExpectedSize() == null ? 0L : record.getExpectedSize())
                .cleanupPattern(record.getCleanupPattern())
                .status(record.getStatus() == null ? null : record.getStatus().getValue())
                .progress(record.getProgress() == null ? 0 : record.getProgress())
                .totalBytes(record.getTotalBytes() == null ? 0L : record.getTotalBytes())
                .downloadedBytes(record.getDownloadedBytes() == null ? 0L : record.getDownloadedBytes())
                .speedBytesPerSec(record.getSpeedBytesPerSec() == null ? 0L : record.getSpeedBytesPerSec())
                .error(record.getError())
                .createdAtMillis(record.getCreatedAtMillis() == null ? 0L : record.getCreatedAtMillis())
                .createdAt(record.getCreatedAt())
                .createTime(now)
                .updateTime(now)
                .build());
    }

    @Override
    public List<DownloadRecord> findAll() {
        List<DownloadTaskPO> rows = downloadTaskMapper.selectList(null);
        List<DownloadRecord> result = new ArrayList<>(rows.size());
        for (DownloadTaskPO po : rows) {
            result.add(toRecord(po));
        }
        result.sort(Comparator.comparingLong(record -> record.getCreatedAtMillis() == null ? 0L : record.getCreatedAtMillis()));
        return result;
    }

    @Override
    public DownloadRecord findById(String id) {
        DownloadTaskPO po = downloadTaskMapper.selectById(id);
        return po == null ? null : toRecord(po);
    }

    @Override
    public void delete(String id) {
        // 不用 deleteById：MP 的 deleteById(Serializable) 是接口 default 方法，native 下代理无法分发
        downloadTaskMapper.delete(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<DownloadTaskPO>()
                .eq("id", id));
    }

    @Override
    public void clearFile(String id) {
        downloadTaskMapper.clearFile(id, LocalDateTime.now().toString());
    }

    @Override
    public int deleteFinished() {
        return downloadTaskMapper.delete(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<DownloadTaskPO>()
                .in("status", DownloadTaskStatusEnum.COMPLETED.getValue(),
                        DownloadTaskStatusEnum.FAILED.getValue(),
                        DownloadTaskStatusEnum.CANCELLED.getValue()));
    }

    private DownloadRecord toRecord(DownloadTaskPO po) {
        return DownloadRecord.builder()
                .id(po.getId())
                .source(DownloadSourceEnum.fromValue(po.getSource()))
                .sourceId(po.getSourceId())
                .title(po.getTitle())
                .fileUrl(po.getFileUrl())
                .filename(po.getFilename())
                .saveDir(po.getSaveDir())
                .filePath(po.getFilePath())
                .fileLastModified(po.getFileLastModified())
                .expectedSize(po.getExpectedSize())
                .cleanupPattern(po.getCleanupPattern())
                .status(parseStatus(po.getStatus()))
                .progress(po.getProgress())
                .totalBytes(po.getTotalBytes())
                .downloadedBytes(po.getDownloadedBytes())
                .speedBytesPerSec(po.getSpeedBytesPerSec())
                .error(po.getError())
                .createdAtMillis(po.getCreatedAtMillis())
                .updatedAtMillis(po.getUpdateTime() == null
                        ? po.getCreatedAtMillis()
                        : po.getUpdateTime().atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())
                .createdAt(po.getCreatedAt())
                .build();
    }

    /** 未知状态按 failed 处理，避免前端出现无法识别的状态值 */
    private DownloadTaskStatusEnum parseStatus(String value) {
        if (value == null || value.isBlank()) {
            return DownloadTaskStatusEnum.PENDING;
        }
        for (DownloadTaskStatusEnum item : DownloadTaskStatusEnum.values()) {
            if (item.getValue().equalsIgnoreCase(value)) {
                return item;
            }
        }
        return DownloadTaskStatusEnum.FAILED;
    }
}
