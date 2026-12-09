package net.kick.bis.domain.workshop.service;

/*
 * 文件职责：工坊数据源工厂，按 app_config 中的 workshop_data_source 选择实现。
 * 所属层：领域服务层（domain.workshop）。
 * 关键依赖：Spring 注入的全部 IWorkshopDataSource 实现、IConfigStore。
 * 数据流：WorkshopService → get() → EnumMap 索引 + 当前配置 → 具体数据源。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.types.enums.WorkshopDataSourceEnum;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 工坊数据源工厂。
 *
 * <p>扩展方式：新增一个 {@code @Component} 的 {@link IWorkshopDataSource} 实现并在
 * {@link IWorkshopDataSource#source()} 返回新枚举值即可，无需修改本类或 WorkshopService。
 *
 * <p>生命周期：Spring 单例（@Component），构造时建立不可变索引。
 * 线程安全：索引在构造后只读；每次 get() 读取一次配置，返回的 Spring Bean 本身线程安全。
 *
 * <p>持有的可变状态：无（sources 构造后只读）。
 */
@Slf4j
@Component
public class WorkshopDataSourceFactory {

    private final Map<WorkshopDataSourceEnum, IWorkshopDataSource> sources;
    private final IConfigStore configStore;

    public WorkshopDataSourceFactory(List<IWorkshopDataSource> dataSources, IConfigStore configStore) {
        this.configStore = configStore;
        Map<WorkshopDataSourceEnum, IWorkshopDataSource> indexed = new EnumMap<>(WorkshopDataSourceEnum.class);
        for (IWorkshopDataSource source : dataSources) {
            if (source.source() == null) {
                throw new IllegalStateException("工坊数据源未声明枚举值：" + source.getClass().getName());
            }
            IWorkshopDataSource previous = indexed.put(source.source(), source);
            if (previous != null) {
                throw new IllegalStateException("工坊数据源枚举重复：" + source.source()
                        + "，冲突实现：" + previous.getClass().getName() + " / " + source.getClass().getName());
            }
        }
        this.sources = Map.copyOf(indexed);
    }

    /**
     * 按当前设置返回数据源；配置缺失或非法时回退老唐镜像。
     *
     * @return 当前数据源实现，永不为 null
     * @throws IllegalStateException 配置指向的实现没有注册
     * 副作用：只读 app_config 表
     */
    public IWorkshopDataSource get() {
        String configured = configStore.get().getWorkshopDataSource();
        WorkshopDataSourceEnum selected;
        try {
            selected = WorkshopDataSourceEnum.fromValue(configured);
        } catch (IllegalArgumentException e) {
            log.warn("工坊数据源配置非法，回退老唐镜像: {}", configured);
            selected = WorkshopDataSourceEnum.LAOYUTANG;
        }
        IWorkshopDataSource source = sources.get(selected);
        if (source == null) {
            throw new IllegalStateException("工坊数据源未注册：" + selected.getValue());
        }
        return source;
    }
}
