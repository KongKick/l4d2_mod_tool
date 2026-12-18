package net.kick.bis.domain.agent.service.armory.mcp.server.configMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— updateConfig 工具的入参。
 * 职责：承载“只修改传入字段”的局部更新请求；所有字段可空，null 表示保持原值不变。
 * 说明：全部字段都要标 @ToolParam(required = false)，否则 Spring AI 默认把字段当必填，
 *      模型每次都得把所有配置项重新填一遍。
 */

import lombok.Data;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Objects;
import java.util.stream.Stream;

/**
 * 常规配置局部更新请求（AI 工具入参）。
 */
@Data
public class McpConfigUpdate {

    @ToolParam(required = false, description = "回收站自动清理的保留天数，0 表示永不清理")
    private Integer recycleRetentionDays;

    @ToolParam(required = false, description = "是否开启全局 HTTP 代理")
    private Boolean networkProxyEnabled;

    @ToolParam(required = false, description = "HTTP 代理主机，例如 127.0.0.1")
    private String networkProxyHost;

    @ToolParam(required = false, description = "HTTP 代理端口，1~65535")
    private Integer networkProxyPort;

    @ToolParam(required = false, description = "是否开启 Steam CDN 优选 IP 加速")
    private Boolean workshopIpEnabled;

    @ToolParam(required = false, description = "优选 IP 模式：auto（自动）或 manual（手动）")
    private String workshopIpMode;

    @ToolParam(required = false, description = "手动模式下的固定优选 IP 地址")
    private String workshopFixedIp;

    @ToolParam(required = false, description = "工坊数据源：laoyutang（老唐镜像）或 zhrradiant（ZHR 镜像）")
    private String workshopDataSource;

    @ToolParam(required = false, description = "工坊 DNS 模式：system（系统 DNS）、dnspod（腾讯 DNS）、alidns（阿里 DNS）或 custom（自定义）")
    private String workshopDnsMode;

    @ToolParam(required = false, description = "自定义工坊 DNS 地址，仅在 workshopDnsMode 为 custom 时使用")
    private String workshopDnsCustomAddress;

    @ToolParam(required = false, description = "是否开启工坊信息（.meta）存储；关闭后 Mod 列表缺少工坊标题、作者、标签等信息")
    private Boolean workshopMetaEnabled;

    @ToolParam(required = false, description = "是否开启 Mod 更新检测（需要工坊信息存储处于开启状态）")
    private Boolean workshopUpdateCheckEnabled;

    @ToolParam(required = false, description = "是否开启工坊内容翻译")
    private Boolean workshopTranslateEnabled;

    @ToolParam(required = false, description = "工坊翻译服务商：microsoft（微软翻译）、yandex 或 custom（自定义 AI）")
    private String workshopTranslateProvider;

    @ToolParam(required = false, description = "翻译源语言：auto 或 zh-Hans、en、ja、ko、ru、fr、de、es")
    private String workshopTranslateSourceLang;

    @ToolParam(required = false, description = "翻译目标语言，不能为 auto；可选 zh-Hans、en、ja、ko、ru、fr、de、es")
    private String workshopTranslateTargetLang;

    @ToolParam(required = false, description = "自定义 AI 翻译 Base URL，仅在翻译服务商为 custom 时使用")
    private String workshopTranslateCustomBaseUrl;

    @ToolParam(required = false, description = "自定义 AI 翻译模型 ID，仅在翻译服务商为 custom 时使用")
    private String workshopTranslateCustomModelId;

    /** 是否至少传入了一个需要修改的字段 */
    public boolean hasAnyValue() {
        return Stream.of(recycleRetentionDays, networkProxyEnabled, networkProxyHost, networkProxyPort,
                        workshopIpEnabled, workshopIpMode, workshopFixedIp, workshopDataSource, workshopDnsMode,
                        workshopDnsCustomAddress, workshopMetaEnabled, workshopUpdateCheckEnabled,
                        workshopTranslateEnabled, workshopTranslateProvider, workshopTranslateSourceLang,
                        workshopTranslateTargetLang, workshopTranslateCustomBaseUrl, workshopTranslateCustomModelId)
                .anyMatch(Objects::nonNull);
    }
}