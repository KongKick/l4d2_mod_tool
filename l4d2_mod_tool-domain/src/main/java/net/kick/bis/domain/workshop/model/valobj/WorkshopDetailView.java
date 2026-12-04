package net.kick.bis.domain.workshop.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 工坊详情页：主物品 + 合集子项 + 图集 + 标签。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkshopDetailView {

    /** 请求的根物品 ID（收藏集为合集 ID，普通物品为自身 ID），与前端传入的 id 一致 */
    private String rootId;
    /** 根物品详情；解析失败时为 null */
    private WorkshopItem main;
    /** 合集子项（收藏集才有；普通物品可为空列表或仅含 main 的副本） */
    private List<WorkshopItem> items;
    /** 可下载条目数（items 中 downloadable=true 的数量），用于前端显示“可下载 N 项” */
    private int downloadableCount;
    /** 预览图 URL 列表（Steam 图集），元素为完整 http(s) 图片地址 */
    private List<String> previews;
    /** 标签列表，原样取自工坊页面（如 Action、Co-op），未做中文映射 */
    private List<String> tags;
}
