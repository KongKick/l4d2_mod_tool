package net.kick.bis.domain.workshop.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 工坊详情页的增强信息，由具体数据源解析后交给统一的详情编排合并。
 *
 * <p>图集/标签/作者/描述属于可选信息，获取失败时返回空值即可，不能影响主条目与下载项。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkshopDetailExtras {

    /** 预览图 URL 列表，可能包含数据源自己的图片加速地址 */
    private List<String> previews;
    /** 标签列表，原样取自数据源 */
    private List<String> tags;
    /** 物品描述，可能是 HTML 或纯文本，未清洗 */
    private String description;
    /** 作者显示名 */
    private String creator;
    /** 远端最后更新时间，epoch 秒；未知时为 null */
    private Long timeUpdated;
}
