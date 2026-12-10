package net.kick.bis.domain.workshop.service.translate;

/*
 * 文件职责：工坊翻译服务商工厂，把 Spring 注入的策略实现按枚举建索引。
 * 所属层：领域服务层（domain.workshop.service.translate）。
 * 关键依赖：IWorkshopTranslateProvider 实现列表。
 * 数据流：WorkshopTranslationService → 工厂 → 具体 Provider；新增服务商只加实现类。
 */

import net.kick.bis.domain.workshop.adapter.port.IWorkshopTranslateProvider;
import net.kick.bis.types.enums.WorkshopTranslateProviderEnum;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 工坊翻译服务商工厂。
 *
 * <p>生命周期：Spring 单例（@Component），构造时一次性建索引。
 * 线程安全：索引构造后只读，可安全并发访问。
 *
 * <p>持有的可变状态：无（EnumMap 构造后不再修改）。
 */
@Component
public class WorkshopTranslateProviderFactory {

    private final Map<WorkshopTranslateProviderEnum, IWorkshopTranslateProvider> providers;

    public WorkshopTranslateProviderFactory(List<IWorkshopTranslateProvider> providerList) {
        Map<WorkshopTranslateProviderEnum, IWorkshopTranslateProvider> index =
                new EnumMap<>(WorkshopTranslateProviderEnum.class);
        for (IWorkshopTranslateProvider provider : providerList) {
            index.put(provider.provider(), provider);
        }
        this.providers = index;
    }

    /**
     * 按服务商取得实现。
     *
     * @param provider 服务商枚举
     * @return 对应实现
     * @throws IllegalArgumentException 服务商没有注册实现
     */
    public IWorkshopTranslateProvider get(WorkshopTranslateProviderEnum provider) {
        IWorkshopTranslateProvider implementation = providers.get(provider);
        if (implementation == null) {
            throw new IllegalArgumentException("翻译服务未实现：" + provider);
        }
        return implementation;
    }
}
