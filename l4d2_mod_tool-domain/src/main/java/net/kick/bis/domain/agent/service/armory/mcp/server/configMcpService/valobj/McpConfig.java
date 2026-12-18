package net.kick.bis.domain.agent.service.armory.mcp.server.configMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— getConfig 工具的返回值。
 * 职责：向 AI 模型展示软件当前配置的摘要视图，字段带中文含义对齐前端设置页。
 * 说明：故意不包含翻译 API Key 明文，只返回是否已配置的布尔值。
 */

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.util.List;

/**
 * 软件当前配置视图（AI 工具返回值）。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpConfig {

    /** 游戏根目录（Left 4 Dead 2 安装目录）；null 表示尚未设置 */
    private String gameDir;

    /** addons 目录（由游戏根目录派生）；null 表示尚未设置 */
    private String addonDir;

    /** 自定义启动程序路径；空字符串表示自动识别 left4dead2.exe */
    private String gameExe;

    /** 最近使用过的游戏根目录历史，最新在前 */
    private List<String> gameDirHistory;

    /** 回收站自动清理保留天数；0 表示永不清理 */
    private Integer recycleRetentionDays;

    /** 全局 HTTP 代理开关 */
    private Boolean networkProxyEnabled;

    /** HTTP 代理主机 */
    private String networkProxyHost;

    /** HTTP 代理端口 */
    private Integer networkProxyPort;

    /** Steam CDN 优选 IP 加速开关 */
    private Boolean workshopIpEnabled;

    /** 优选 IP 模式：auto（自动）/ manual（手动） */
    private String workshopIpMode;

    /** 手动模式下的固定优选 IP */
    private String workshopFixedIp;

    /** 工坊数据源：laoyutang（老唐镜像）/ zhrradiant（ZHR 镜像） */
    private String workshopDataSource;

    /** 工坊 DNS 模式：system / dnspod / alidns / custom */
    private String workshopDnsMode;

    /** 自定义工坊 DNS 地址 */
    private String workshopDnsCustomAddress;

    /** 工坊信息（.meta）存储开关 */
    private Boolean workshopMetaEnabled;

    /** Mod 更新检测开关 */
    private Boolean workshopUpdateCheckEnabled;

    /** 上次检查更新时间，格式 yyyy-MM-dd HH:mm；从未检查为 null */
    private String workshopLastUpdateCheck;

    /** 工坊翻译开关 */
    private Boolean workshopTranslateEnabled;

    /** 工坊翻译服务商：microsoft / yandex / custom */
    private String workshopTranslateProvider;

    /** 翻译源语言：auto 或语言值（zh-Hans、en、ja、ko、ru、fr、de、es） */
    private String workshopTranslateSourceLang;

    /** 翻译目标语言：语言值（不能为 auto） */
    private String workshopTranslateTargetLang;

    /** 自定义 AI 翻译 Base URL */
    private String workshopTranslateCustomBaseUrl;

    /** 自定义 AI 翻译模型 ID */
    private String workshopTranslateCustomModelId;

    /** 自定义 AI 翻译 API Key 是否已配置（出于安全不返回明文） */
    private boolean workshopTranslateCustomApiKeySet;
}