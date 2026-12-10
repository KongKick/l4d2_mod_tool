package net.kick.bis.domain.workshop.service;

import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailExtras;
import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailView;
import net.kick.bis.domain.workshop.model.valobj.WorkshopGroup;
import net.kick.bis.domain.workshop.model.valobj.WorkshopList;

import java.util.List;
import java.util.Map;

/**
 * 创意工坊解析与浏览领域服务：调用第三方工坊镜像 API 完成链接/ID 解析、浏览列表与详情增强。
 */
public interface IWorkshopService {

    /**
     * 解析输入的链接/ID 列表，逐个抓取工坊条目。
     *
     * @param input 文本，可含多个链接/ID（逗号、分号、空白分隔）
     * @return 每个根条目的分组（含合集子项）
     * @throws IllegalArgumentException 输入中没有任何有效 ID
     * @throws IllegalStateException 所有条目都解析失败
     * 副作用：发起 1 次以上的工坊镜像 HTTP 请求（每 100 个 ID 一批）
     */
    List<WorkshopGroup> parse(String input);

    /**
     * 工坊浏览列表：按 page/q/sort/tags/filetype 组装查询参数并解析返回条目。
     *
     * @param page     页码，小于 1 时按 1 处理
     * @param query    关键词，可空
     * @param sort     排序，未知值回退 trend
     * @param fileType 文件类型过滤，可空
     * @param tags     标签列表，可空
     * @return 条目列表与总数（上游未给 total 时用条目数）
     * @throws IllegalStateException HTTP 非 200 或网络失败
     * 副作用：发起工坊镜像 HTTP GET
     */
    WorkshopList list(int page, String query, String sort, String fileType, List<String> tags);

    /**
     * 工坊详情：复用解析结果拿可下载项，再补图集/标签/作者。
     *
     * @param id 工坊 ID，必须为 1~20 位数字
     * @return 详情视图；增强信息（图集/标签/描述）获取失败时只降级，不影响下载项
     * @throws IllegalArgumentException ID 非法
     * @throws IllegalStateException 主条目解析失败或上游错误
     * 副作用：发起 2 次以上工坊镜像 HTTP 请求
     */
    WorkshopDetailView detailView(String id);

    /**
     * 只取工坊详情增强信息（预览图 / 标签 / 作者 / 描述），不解析下载条目。
     *
     * <p>下载任务详情只需要展示图集与标签，不需要可下载项，因此可跳过 /parse，
     * 避免为了预览图多等一次完整条目解析。
     *
     * @param id 工坊 ID，必须为 1~20 位数字
     * @return 增强信息；上游无数据时返回空对象
     * @throws IllegalArgumentException ID 非法
     * @throws IllegalStateException 上游错误
     * 副作用：发起 1 次工坊镜像 HTTP 请求
     */
    WorkshopDetailExtras detailExtras(String id);

    /**
     * 批量查询工坊物品的远端更新时间。
     *
     * @param ids 工坊 ID 列表，调用方去重
     * @return 工坊 ID → 远端最后更新时间（epoch 秒）；查不到或不可用的条目不出现在结果中
     * @throws IllegalArgumentException ID 列表为空或含非法值
     * @throws IllegalStateException 上游失败
     * 副作用：按来源批量调用工坊镜像 HTTP 接口
     */
    Map<String, Long> updateTimes(List<String> ids);
}
