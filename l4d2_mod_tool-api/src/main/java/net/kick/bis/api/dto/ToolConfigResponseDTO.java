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

    /** 是否开启 Steam CDN 优选 IP 加速 */
    private Boolean workshopIpEnabled;

    /** 优选 IP 加速模式：auto / manual */
    private String workshopIpMode;

    /** 手动模式固定 IP；空表示未指定 */
    private String workshopFixedIp;

    /** 工坊数据源：laoyutang / zhrradiant */
    private String workshopDataSource;

    /** 工坊 DNS 模式：system / dnspod / alidns / custom */
    private String workshopDnsMode;

    /** 自定义工坊 DNS 地址；仅 custom 模式使用 */
    private String workshopDnsCustomAddress;
}
