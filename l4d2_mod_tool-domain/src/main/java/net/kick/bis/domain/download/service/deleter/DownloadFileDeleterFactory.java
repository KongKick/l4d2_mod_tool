package net.kick.bis.domain.download.service.deleter;

/*
 * 文件职责：下载文件删除器的工厂：按来源类型分派具体删除实现。
 * 所属领域：download。
 * 关键依赖：IDownloadedFileDeleter 的各个实现（Spring 自动注入）。
 * 数据来源/去向：DownloadService 只调用本工厂，不关心有哪几个删除器、如何建索引。
 */

import net.kick.bis.domain.download.adapter.port.IDownloadedFileDeleter;
import net.kick.bis.types.enums.DownloadSourceEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 删除器工厂：登记全部来源的删除实现并按来源分派。
 *
 * <p>为什么单独成类而不是写在 Service 里：
 * <ul>
 *   <li>Service 只表达「删除这个任务的流程」，不承担「有哪几种删除实现、缺省用哪个」的装配职责；</li>
 *   <li>新增下载来源时只加一个删除器实现，本类与 Service 都不用改；</li>
 *   <li>分派规则（含未注册来源的回退）集中在一处，便于单测与排查。</li>
 * </ul>
 *
 * <p>生命周期：Spring 单例；构造时由 Spring 注入全部实现并建立索引，之后只读。
 * <p>线程安全：索引在构造后不可变，可并发调用。
 * <p>持有的可变状态：无。
 */
@Component
public class DownloadFileDeleterFactory {

    /** 来源 → 删除器；构造后只读 */
    private final Map<DownloadSourceEnum, IDownloadedFileDeleter> registry;

    /**
     * @param deleters Spring 注入的全部删除器实现
     */
    @Autowired
    public DownloadFileDeleterFactory(List<IDownloadedFileDeleter> deleters) {
        Map<DownloadSourceEnum, IDownloadedFileDeleter> map = new EnumMap<>(DownloadSourceEnum.class);
        for (IDownloadedFileDeleter deleter : deleters) {
            map.put(deleter.source(), deleter);
        }
        this.registry = Map.copyOf(map);
    }

    /**
     * 按来源取删除器。
     *
     * @param source 下载来源
     * @return 对应实现；未注册的来源回退到直链（直接删除）语义
     * @throws IllegalStateException 连回退实现都缺失（正常装配不会出现）
     */
    public IDownloadedFileDeleter get(DownloadSourceEnum source) {
        IDownloadedFileDeleter deleter = source == null ? null : registry.get(source);
        if (deleter != null) {
            return deleter;
        }
        // 未注册来源统一按「直接删除」处理，避免新增来源漏配时功能不可用
        IDownloadedFileDeleter fallback = registry.get(DownloadSourceEnum.DIRECT);
        if (fallback == null) {
            throw new IllegalStateException("没有可用的下载文件删除器：" + source);
        }
        return fallback;
    }

    /**
     * 是否已注册某个来源的删除器。
     *
     * @param source 下载来源
     * @return true 表示有专门实现（非回退）
     */
    public boolean supports(DownloadSourceEnum source) {
        return source != null && registry.containsKey(source);
    }
}
