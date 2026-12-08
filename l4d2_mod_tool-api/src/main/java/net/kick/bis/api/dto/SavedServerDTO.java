package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求/响应双向 DTO。
 * 职责：收藏服务器记录；作为 POST /api/v1/servers（新增/更新）与 POST /api/v1/servers/delete（按 id 删除）的请求体，
 *       同时是 ServerStorageDTO#servers 的响应元素。
 * 使用方：trigger 层 ServerController#save / #delete（由 ServerRegistryService 持久化到本地 JSON）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 收藏的服务器
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SavedServerDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    // TODO(重构): SavedServerDTO 同时充当保存请求与列表响应元素，id 为空表示新增、非空表示更新，语义依赖调用方约定（见 ServerRegistryService#save），建议拆分请求/响应模型。

    /** 记录 ID，可空：保存时为空表示新增（服务端生成），非空表示更新；删除时必填 */
    private String id;
    /** 显示名称，可空；服务端会去除首尾空白 */
    private String name;
    /** 规范化后的地址 host:port */
    private String address;
    /** 排序权重，越大越靠前 */
    private Integer weight;
    /** 创建时间（ISO-8601 字符串）；仅响应返回，请求忽略 */
    private String createdAt;
    /** 最后更新时间（ISO-8601 字符串）；仅响应返回，请求忽略 */
    private String updatedAt;
}
