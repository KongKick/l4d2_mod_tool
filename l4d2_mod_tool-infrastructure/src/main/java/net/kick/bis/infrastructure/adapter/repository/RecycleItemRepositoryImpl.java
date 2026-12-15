package net.kick.bis.infrastructure.adapter.repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import net.kick.bis.domain.recycle.adapter.repository.IRecycleItemRepository;
import net.kick.bis.domain.recycle.model.valobj.RecycleItemSummary;
import net.kick.bis.infrastructure.dao.mapper.RecycleItemMapper;
import net.kick.bis.infrastructure.dao.po.RecycleItemPO;
import net.kick.bis.types.enums.RecycleKindEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 回收站索引仓储的 SQLite 实现。
 *
 * <p>写入走 SQLite 的 ON CONFLICT UPSERT；读取按 deleted_at 倒序。
 * kind 在库中是字符串，与枚举 value 一一对应。
 */
@Component
public class RecycleItemRepositoryImpl implements IRecycleItemRepository {

    @Autowired
    private RecycleItemMapper recycleItemMapper;

    @Override
    public List<RecycleItemSummary> findAll() {
        List<RecycleItemPO> rows = recycleItemMapper.selectList(
                new QueryWrapper<RecycleItemPO>().orderByDesc("deleted_at"));
        List<RecycleItemSummary> result = new ArrayList<>(rows.size());
        for (RecycleItemPO po : rows) {
            result.add(toSummary(po));
        }
        return result;
    }

    @Override
    public RecycleItemSummary findById(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        RecycleItemPO po = recycleItemMapper.selectById(id);
        return po == null ? null : toSummary(po);
    }

    @Override
    public void upsert(RecycleItemSummary summary) {
        if (summary == null || summary.getId() == null || summary.getId().isBlank()) {
            throw new IllegalArgumentException("回收站条目 ID 不能为空");
        }
        LocalDateTime now = LocalDateTime.now();
        recycleItemMapper.upsert(RecycleItemPO.builder()
                .id(summary.getId())
                .kind(summary.getKind() == null ? RecycleKindEnum.MOD.getValue() : summary.getKind().getValue())
                .title(summary.getTitle())
                .originalName(summary.getOriginalName())
                .originalPath(summary.getOriginalPath())
                .originalLocation(summary.getOriginalLocation())
                .originalRoot(summary.getOriginalRoot())
                .sizeBytes(summary.getSizeBytes())
                .fileCount(summary.getFileCount())
                .payloadDir(summary.getPayloadDir())
                .deletedAt(summary.getDeletedAt())
                .createTime(parseTime(summary.getCreatedAt(), now))
                .updateTime(parseTime(summary.getUpdatedAt(), now))
                .build());
    }

    /**
     * 解析索引行的时间字段。
     *
     * <p>重建索引时用 manifest 的删除时间作为创建时间，保证时间排序与真实删除先后一致；
     * 解析失败或为空时回落到当前时间。
     *
     * @param value ISO-8601 字符串，可为 null
     * @param fallback 兜底时间
     * @return 可用于写入的时间
     */
    private LocalDateTime parseTime(String value, LocalDateTime fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return LocalDateTime.parse(value);
        } catch (Exception e) {
            return fallback;
        }
    }

    @Override
    public void delete(String id) {
        // 不用 deleteById：MP 的 deleteById(Serializable) 是接口 default 方法，native 下代理无法分发
        recycleItemMapper.delete(new QueryWrapper<RecycleItemPO>().eq("id", id));
    }

    @Override
    public void deleteAll() {
        // 逻辑删除全部行；selectList(null) 不触发全表更新，这里直接用条件删除
        recycleItemMapper.delete(new QueryWrapper<RecycleItemPO>());
    }

    private RecycleItemSummary toSummary(RecycleItemPO po) {
        return RecycleItemSummary.builder()
                .id(po.getId())
                .kind(RecycleKindEnum.fromValue(po.getKind()))
                .title(po.getTitle())
                .originalName(po.getOriginalName())
                .originalPath(po.getOriginalPath())
                .originalLocation(po.getOriginalLocation())
                .originalRoot(po.getOriginalRoot())
                .sizeBytes(po.getSizeBytes() == null ? 0L : po.getSizeBytes())
                .fileCount(po.getFileCount() == null ? 0 : po.getFileCount())
                .payloadDir(po.getPayloadDir())
                .deletedAt(po.getDeletedAt())
                .createdAt(po.getCreateTime() == null ? null : po.getCreateTime().toString())
                .updatedAt(po.getUpdateTime() == null ? null : po.getUpdateTime().toString())
                .build();
    }
}
