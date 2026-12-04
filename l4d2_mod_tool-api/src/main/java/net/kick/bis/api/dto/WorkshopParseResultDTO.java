package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载“解析工坊链接/ID”接口的响应数据，对应 POST /api/v1/workshop/parse 的 Response.data。
 * 使用方：trigger 层 WorkshopController#parse 把 WorkshopService#parse 返回的分组列表包装成本对象。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 工坊解析结果，按输入分组返回每组解析出的物品。
 * <p>
 * JSON 字段来源：WorkshopService#parse（Steam 创意工坊页面解析），一个输入 ID/链接对应一个 WorkshopGroupDTO。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkshopParseResultDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 解析分组列表，与请求中的输入项一一对应；单物品输入也占一组，收藏集输入会把子项放进组内 */
    private List<WorkshopGroupDTO> groups;
}
