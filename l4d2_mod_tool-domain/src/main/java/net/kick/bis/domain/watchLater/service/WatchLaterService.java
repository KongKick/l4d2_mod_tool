package net.kick.bis.domain.watchLater.service;

/*
 * 文件职责：稍后再看领域实现：校验工坊 ID、维护加入时间、把快照原样交给仓储。
 * 所属领域：watchLater。
 * 关键依赖：IWatchLaterRepository（SQLite watch_later 表）。
 * 数据流：Controller 传入快照 → 校验/兜底标题/保留原加入时间 → repository.upsert → 返回保存结果。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.watchLater.adapter.repository.IWatchLaterRepository;
import net.kick.bis.domain.watchLater.model.valobj.WatchLaterItem;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 稍后再看：工坊物品的轻量收藏夹。
 *
 * <p>与「下载任务」的区别：这里只记录想稍后处理的物品快照，不触发任何网络请求，
 * 也不随文件落盘变化；真正安装仍然走工坊详情的下载流程。
 *
 * <p>生命周期：Spring 单例（@Service）。
 * 线程安全：无本地状态；写操作串行由 repository 的单连接 SQLite 保证。
 *
 * <p>持有的可变状态：无。
 */
@Slf4j
@Service
public class WatchLaterService implements IWatchLaterService {

    /** 工坊 ID 约束：与 WorkshopService#detailView 保持一致，只接受 1~20 位数字 */
    private static final Pattern WORKSHOP_ID = Pattern.compile("^\\d{1,20}$");

    @Autowired
    private IWatchLaterRepository watchLaterRepository;

    @Override
    public List<WatchLaterItem> list() {
        return watchLaterRepository.findAll();
    }

    /**
     * 加入稍后再看。
     *
     * <p>重复加入只刷新标题/封面/统计等快照字段，保留第一次加入的时间，
     * 这样列表顺序对用户稳定，不会因为手滑多点一次就跳到最前。
     */
    @Override
    public WatchLaterItem add(WatchLaterItem item) {
        if (item == null) {
            throw new IllegalArgumentException("稍后再看条目不能为空");
        }
        String id = normalizeId(item.getPublishedFileId());
        WatchLaterItem existing = watchLaterRepository.findByPublishedFileId(id);
        WatchLaterItem saved = WatchLaterItem.builder()
                .publishedFileId(id)
                .title(StringUtils.isBlank(item.getTitle()) ? "工坊 #" + id : item.getTitle().trim())
                .previewUrl(StringUtils.defaultString(item.getPreviewUrl()))
                .creator(StringUtils.defaultString(item.getCreator()))
                .fileType(item.getFileType())
                .views(Math.max(0, item.getViews()))
                .subscriptions(Math.max(0, item.getSubscriptions()))
                .favorited(Math.max(0, item.getFavorited()))
                .addedAt(existing != null && StringUtils.isNotBlank(existing.getAddedAt())
                        ? existing.getAddedAt()
                        : Instant.now().toString())
                .build();
        watchLaterRepository.upsert(saved);
        return saved;
    }

    @Override
    public boolean remove(String publishedFileId) {
        watchLaterRepository.delete(normalizeId(publishedFileId));
        return true;
    }

    @Override
    public int clear() {
        int removed = watchLaterRepository.deleteAll();
        if (removed > 0) {
            log.info("已清空稍后再看，共 {} 个工坊物品", removed);
        }
        return removed;
    }

    /** 校验并去除首尾空白；非法 ID 直接抛出，由全局异常处理器转成 0002 */
    private String normalizeId(String publishedFileId) {
        String id = StringUtils.trimToEmpty(publishedFileId);
        if (StringUtils.isBlank(id)) {
            throw new IllegalArgumentException("缺少工坊 ID");
        }
        if (!WORKSHOP_ID.matcher(id).matches()) {
            throw new IllegalArgumentException("工坊 ID 不合法：" + id);
        }
        return id;
    }
}