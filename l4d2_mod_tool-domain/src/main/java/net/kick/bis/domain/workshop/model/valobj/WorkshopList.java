package net.kick.bis.domain.workshop.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 工坊列表结果，包含列表项与总数，供前端分页展示。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkshopList {

    /** 当前页的工坊卡片列表，元素为 WorkshopListItem；无结果时为空列表 */
    private List<WorkshopListItem> items;
    /** 结果总数（上游返回的总条数，单位：条），用于前端计算页数；不是当前页条数 */
    private long total;
}
