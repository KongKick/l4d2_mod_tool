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

    /** 是否开启全局 HTTP 代理 */
    private Boolean networkProxyEnabled;

    /** HTTP 代理主机 */
    private String networkProxyHost;

    /** HTTP 代理端口 */
    private Integer networkProxyPort;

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

    /** 是否开启工坊信息存储：下载工坊 Mod 时在 VPK 旁写 .meta 元数据 */
    private Boolean workshopMetaEnabled;

    /** 是否开启 Mod 更新检测：按 24 小时周期检查带 .meta 的工坊 Mod */
    private Boolean workshopUpdateCheckEnabled;

    /** 上次成功完成更新检测的时间，epoch 毫秒；null 表示从未检查 */
    private Long workshopLastUpdateCheck;

    /** 是否开启工坊翻译：打开工坊详情时自动翻译标题与描述 */
    private Boolean workshopTranslateEnabled;

    /** 工坊翻译服务商：microsoft / yandex / custom */
    private String workshopTranslateProvider;

    /** 源语言：auto 表示自动检测 */
    private String workshopTranslateSourceLang;

    /** 目标语言 */
    private String workshopTranslateTargetLang;

    /** 自定义 AI 翻译 Base URL */
    private String workshopTranslateCustomBaseUrl;

    /** 自定义 AI 翻译模型 ID */
    private String workshopTranslateCustomModelId;

    /** 是否已保存自定义 AI API Key；只返回布尔值，不返回 Key 本身 */
    private Boolean workshopTranslateCustomApiKeySet;
}
