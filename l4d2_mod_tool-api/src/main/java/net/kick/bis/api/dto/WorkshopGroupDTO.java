package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应嵌套 DTO。
 * 职责：工坊解析结果的分组模型，作为 WorkshopParseResultDTO#groups 的元素：一个输入（链接或 ID）对应一组。
 * 使用方：trigger 层 WorkshopController#parse（由 WorkshopService#parse 返回）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 一个工坊链接/ID 的解析结果（合集会把子项收进 items）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkshopGroupDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 该组的根物品 ID；输入为链接时从 URL 中提取，输入为纯 ID 时即原值 */
    private String rootId;
    /** 根物品详情；输入无法解析时为 null */
    private WorkshopItemDTO main;
    /** 合集子项列表；普通物品时为空列表或仅含 main 的副本 */
    private List<WorkshopItemDTO> items;
    /** 可下载条目数（items 中 downloadable=true 的数量） */
    private int downloadableCount;
}
