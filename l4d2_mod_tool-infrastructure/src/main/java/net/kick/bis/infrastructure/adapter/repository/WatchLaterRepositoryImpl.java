package net.kick.bis.infrastructure.adapter.repository;

/*
 * 文件职责：稍后再看仓储的 SQLite 实现，负责 PO ↔ 领域对象转换。
 * 所属层：infrastructure / adapter.repository。
 * 关键依赖：WatchLaterMapper、WatchLaterPO。
 * 数据流：WatchLaterService → IWatchLaterRepository → 本类 → watch_later 表。
 */

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import net.kick.bis.domain.watchLater.adapter.repository.IWatchLaterRepository;
import net.kick.bis.domain.watchLater.model.valobj.WatchLaterItem;
import net.kick.bis.infrastructure.dao.mapper.WatchLaterMapper;
import net.kick.bis.infrastructure.dao.po.WatchLaterPO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 稍后再看仓储的 SQLite 实现。
 *
 * <p>列表按 added_at 倒序（ISO-8601 文本，字典序与时间一致），新加入的排在最前；
 * 写入走 ON CONFLICT UPSERT，逻辑删除过的记录再次加入会恢复原行。
 */
@Component
public class WatchLaterRepositoryImpl implements IWatchLaterRepository {

    private static final String COLUMN_ADDED_AT = "added_at";

    @Autowired
    private WatchLaterMapper watchLaterMapper;

    @Override
    public List<WatchLaterItem> findAll() {
        List<WatchLaterPO> rows = watchLaterMapper.selectList(
                new QueryWrapper<WatchLaterPO>().orderByDesc(COLUMN_ADDED_AT));
        List<WatchLaterItem> result = new ArrayList<>(rows.size());
        for (WatchLaterPO po : rows) {
            result.add(toItem(po));
        }
        return result;
    }

    @Override
    public WatchLaterItem findByPublishedFileId(String publishedFileId) {
        WatchLaterPO po = watchLaterMapper.selectById(publishedFileId);
        return po == null ? null : toItem(po);
    }

    @Override
    public void upsert(WatchLaterItem item) {
        LocalDateTime now = LocalDateTime.now();
        watchLaterMapper.upsert(WatchLaterPO.builder()
                .publishedFileId(item.getPublishedFileId())
                .title(item.getTitle())
                .previewUrl(item.getPreviewUrl())
                .creator(item.getCreator())
                .fileType(item.getFileType())
                .views(item.getViews())
                .subscriptions(item.getSubscriptions())
                .favorited(item.getFavorited())
                .addedAt(item.getAddedAt())
                .createTime(now)
                .updateTime(now)
                .build());
    }

    @Override
    public void delete(String publishedFileId) {
        // 不用 BaseMapper#deleteById：MyBatis-Plus 3.5.18 把 deleteById(Serializable) 实现成接口 default 方法，
        // native image 下 MybatisMapperProxy 调用默认方法时拿不到 mapperInterface/sqlSession，会直接抛异常。
        // 这里用等价的 QueryWrapper 删除，仍然是 @TableLogic 的逻辑删除。
        watchLaterMapper.delete(new QueryWrapper<WatchLaterPO>().eq("published_file_id", publishedFileId));
    }

    @Override
    public int deleteAll() {
        return watchLaterMapper.delete(new QueryWrapper<>());
    }

    private WatchLaterItem toItem(WatchLaterPO po) {
        return WatchLaterItem.builder()
                .publishedFileId(po.getPublishedFileId())
                .title(po.getTitle() == null ? "" : po.getTitle())
                .previewUrl(po.getPreviewUrl() == null ? "" : po.getPreviewUrl())
                .creator(po.getCreator() == null ? "" : po.getCreator())
                .fileType(po.getFileType() == null ? 0 : po.getFileType())
                .views(po.getViews() == null ? 0L : po.getViews())
                .subscriptions(po.getSubscriptions() == null ? 0L : po.getSubscriptions())
                .favorited(po.getFavorited() == null ? 0L : po.getFavorited())
                .addedAt(po.getAddedAt() == null ? "" : po.getAddedAt())
                .build();
    }
}