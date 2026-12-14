package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：稍后再看列表，作为 GET /api/v1/workshop/watch-later 的返回体。
 * 使用方：trigger 层 WatchLaterController#list，前端工坊页「稍后再看」弹窗。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 稍后再看列表。
 *
 * <p>列表按加入时间倒序；total 与 items.size() 一致，单独给出便于前端直接显示数量。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WatchLaterListDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 条目列表，按加入时间倒序 */
    private List<WatchLaterItemDTO> items;
    /** 条目总数 */
    private int total;
}