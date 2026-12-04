package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载“读取本地工具配置”接口的响应数据，对应 GET /api/v1/toolConfig 的 Response.data。
 * 使用方：trigger 层 ToolConfigController#getConfig（读取 ToolConfigStore 当前配置）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 本地工具配置响应
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolConfigResponseDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** L4D2 addons 目录 */
    private String addonDir;

    /** 回收站自动清理保留天数：0 表示永不自动清理 */
    private Integer recycleRetentionDays;
}
