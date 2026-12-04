package net.kick.bis.domain.workshop.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 一个工坊链接/ID 的解析结果（合集会把子项收进 items）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkshopGroup {

    /** 该组的根物品 ID；输入为链接时从 URL 中提取，输入为纯 ID 时即原值 */
    private String rootId;
    /** 根物品详情；输入无法解析时为 null */
    private WorkshopItem main;
    /** 合集子项列表；普通物品时为空列表或仅含 main 的副本 */
    private List<WorkshopItem> items;
    /** 可下载条目数（items 中 downloadable=true 的数量） */
    private int downloadableCount;
}
