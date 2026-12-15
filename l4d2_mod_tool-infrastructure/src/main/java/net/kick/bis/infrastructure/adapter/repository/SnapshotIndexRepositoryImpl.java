package net.kick.bis.infrastructure.adapter.repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import net.kick.bis.domain.snapshot.adapter.repository.ISnapshotIndexRepository;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotSummary;
import net.kick.bis.infrastructure.dao.mapper.SnapshotMapper;
import net.kick.bis.infrastructure.dao.po.SnapshotPO;
import net.kick.bis.types.enums.SnapshotTypeEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 快照索引仓储的 SQLite 实现。
 *
 * <p>只负责摘要字段的持久化；返回的 SnapshotSummary 不包含 corrupt/error，
 * 磁盘目录是否仍存在由 SnapshotService 在列表时与文件系统比对。
 */
@Component
public class SnapshotIndexRepositoryImpl implements ISnapshotIndexRepository {

    @Autowired
    private SnapshotMapper snapshotMapper;

    @Override
    public List<SnapshotSummary> findAll() {
        List<SnapshotPO> rows = snapshotMapper.selectList(null);
        List<SnapshotSummary> result = new ArrayList<>(rows.size());
        for (SnapshotPO po : rows) {
            result.add(toSummary(po));
        }
        result.sort(Comparator.comparing(SnapshotSummary::getCreatedAt,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return result;
    }

    @Override
    public void upsert(SnapshotSummary summary) {
        LocalDateTime now = LocalDateTime.now();
        snapshotMapper.upsert(SnapshotPO.builder()
                .id(summary.getId())
                .name(summary.getName())
                .type(summary.getType() == null ? null : summary.getType().getValue())
                .createdAt(summary.getCreatedAt())
                .sourceRoot(summary.getSourceRoot())
                .itemCount(summary.getItemCount() == null ? 0 : summary.getItemCount())
                .totalBytes(summary.getTotalBytes() == null ? 0L : summary.getTotalBytes())
                .directory(summary.getDirectory())
                .hasAddonList(Boolean.TRUE.equals(summary.getHasAddonList()))
                .createTime(now)
                .updateTime(now)
                .build());
    }

    @Override
    public void delete(String id) {
        // 不用 deleteById：MP 的 deleteById(Serializable) 是接口 default 方法，native 下代理无法分发
        snapshotMapper.delete(new QueryWrapper<SnapshotPO>().eq("id", id));
    }

    @Override
    public void deleteExcept(List<String> keepIds) {
        if (keepIds == null || keepIds.isEmpty()) {
            // 快照目录暂时不可读时不清理，避免误删全部索引
            return;
        }
        snapshotMapper.softDeleteExcept(keepIds, LocalDateTime.now());
    }

    private SnapshotSummary toSummary(SnapshotPO po) {
        return SnapshotSummary.builder()
                .id(po.getId())
                .name(po.getName())
                .type(parseType(po.getType()))
                .createdAt(po.getCreatedAt())
                .sourceRoot(po.getSourceRoot())
                .itemCount(po.getItemCount())
                .totalBytes(po.getTotalBytes())
                .directory(po.getDirectory())
                .hasAddonList(po.getHasAddonList())
                .corrupt(false)
                .build();
    }

    /** 未知类型返回 null，由调用方按损坏清单处理 */
    private SnapshotTypeEnum parseType(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return SnapshotTypeEnum.fromValue(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
