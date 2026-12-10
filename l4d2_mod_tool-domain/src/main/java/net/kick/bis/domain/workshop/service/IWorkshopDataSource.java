package net.kick.bis.domain.workshop.service;

import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailExtras;
import net.kick.bis.domain.workshop.model.valobj.WorkshopGroup;
import net.kick.bis.types.enums.WorkshopDataSourceEnum;

import java.util.List;
import java.util.Map;

/**
 * 单个创意工坊数据源的领域接口。
 *
 * <p>该接口只暴露“某个来源如何取列表、如何解析单个根条目、如何取详情增强信息”三件事；
 * 输入文本提取、多条目容错、合集展开后的详情合并等公共流程由 {@link AbstractWorkshopDataSource} 统一实现。
 *
 * <p>实现类必须用 {@code @Component} 注册，并在 {@link #source()} 返回自己的枚举值；
 * 新增来源不需要修改 {@link WorkshopService} 或工厂。
 */
public interface IWorkshopDataSource extends IWorkshopService {

    /**
     * 当前实现对应的数据源枚举。
     *
     * @return 数据源枚举，不能为 null
     */
    WorkshopDataSourceEnum source();

    /**
     * 解析单个根条目（不处理输入文本拆分与多条目容错）。
     *
     * @param rootId 1~20 位数字工坊 ID
     * @return 根条目与合集子项
     * @throws IllegalArgumentException ID 非法
     * @throws IllegalStateException 上游失败或条目不存在
     * 副作用：发起数据源 HTTP 请求
     */
    WorkshopGroup parseRoot(String rootId);

    /**
     * 获取详情的增强信息（图集、标签、描述、作者）。
     *
     * @param id 工坊 ID
     * @return 增强信息；没有可选信息时返回空对象，不能返回 null
     * @throws IllegalStateException 上游失败
     * 副作用：发起数据源 HTTP 请求
     */
    WorkshopDetailExtras detailExtras(String id);

    /**
     * 批量查询当前来源的远端更新时间。
     *
     * @param ids 工坊 ID 列表
     * @return 工坊 ID → epoch 秒；不可用或已下架的条目不出现在结果中
     * @throws IllegalStateException 上游失败
     * 副作用：发起数据源 HTTP 请求（按来源批量上限分批）
     */
    Map<String, Long> updateTimes(List<String> ids);
}
