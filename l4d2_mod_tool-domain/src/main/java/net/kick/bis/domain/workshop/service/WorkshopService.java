package net.kick.bis.domain.workshop.service;

/*
 * 文件职责：创意工坊领域服务门面，按设置中的“数据源”把请求分派给对应实现。
 * 所属层：领域服务层（domain.workshop），被 trigger 层 WorkshopController 通过 IWorkshopService 调用。
 * 关键依赖：WorkshopDataSourceFactory（读取 app_config 的 workshop_data_source 并选择实现）。
 * 数据流：Controller → 本门面 → 工厂 → LaoyutangWorkshopDataSource / ZhrradiantWorkshopDataSource。
 */

import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailExtras;
import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailView;
import net.kick.bis.domain.workshop.model.valobj.WorkshopGroup;
import net.kick.bis.domain.workshop.model.valobj.WorkshopList;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 创意工坊解析与浏览领域服务门面。
 *
 * <p>本类只负责“按当前配置选源并委托”，不包含任何来源字段解析；
 * 新增来源时只增加 {@link IWorkshopDataSource} 实现，不需要修改本类。
 *
 * <p>生命周期：Spring 单例（@Service）。
 * 线程安全：无可变状态；每次调用由工厂读取当前配置，切换数据源后下一次请求立即生效。
 *
 * <p>持有的可变状态：无。
 */
@Service
public class WorkshopService implements IWorkshopService {

    @Autowired
    private WorkshopDataSourceFactory dataSourceFactory;

    @Override
    public List<WorkshopGroup> parse(String input) {
        return dataSourceFactory.get().parse(input);
    }

    @Override
    public WorkshopList list(int page, String query, String sort, String fileType, List<String> tags) {
        return dataSourceFactory.get().list(page, query, sort, fileType, tags);
    }

    @Override
    public WorkshopDetailView detailView(String id) {
        return dataSourceFactory.get().detailView(id);
    }

    @Override
    public WorkshopDetailExtras detailExtras(String id) {
        return dataSourceFactory.get().detailExtras(id);
    }

    @Override
    public Map<String, Long> updateTimes(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new IllegalArgumentException("没有需要检测的工坊 ID");
        }
        return dataSourceFactory.get().updateTimes(ids);
    }
}
