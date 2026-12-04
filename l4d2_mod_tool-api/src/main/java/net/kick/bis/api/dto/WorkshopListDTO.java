package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载“工坊浏览列表”接口的响应数据，对应 GET /api/v1/workshop/list 的 Response.data。
 * 使用方：trigger 层 WorkshopController#list，由 WorkshopService#list 组装（page 分页参数透传，服务端不支持 pageSize）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 工坊列表结果，包含列表项与总数，供前端分页展示。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkshopListDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 当前页的工坊卡片列表，元素为 WorkshopListItemDTO；无结果时为空列表 */
    private List<WorkshopListItemDTO> items;
    /** 结果总数（Steam 返回的总条数，单位：条），用于前端计算页数；不是当前页条数 */
    private long total;
}
