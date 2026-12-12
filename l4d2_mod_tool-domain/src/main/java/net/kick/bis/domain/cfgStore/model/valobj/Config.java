package net.kick.bis.domain.cfgStore.model.valobj;

import lombok.Data;

import java.util.List;

/** 应用配置（对应 SQLite 的 app_config 表），包含游戏根目录、自定义启动程序、addons 目录、游戏目录历史、回收站保留天数、网络加速、网络代理、工坊数据源、工坊 DNS、工坊数据与工坊翻译。 */
@Data
public class Config {
    /** L4D2 游戏根目录（包含 left4dead2 文件夹） */
    private String gameDir;
    /** 用户自定义启动程序绝对路径；空表示自动使用游戏根目录下的 left4dead2.exe */
    private String gameExe;
    /** L4D2 addons 目录（由游戏根目录派生，兼容旧配置直接保存） */
    private String addonDir;
    /** 最近选择的游戏根目录，最新的在前；持久化为 app_config 中的 JSON 数组 */
    private List<GameDirHistoryEntry> gameDirHistory;
    /** 回收站自动清理保留天数：0 表示永不自动清理 */
    private Integer recycleRetentionDays;
    /** 是否开启全局 HTTP 代理 */
    private Boolean networkProxyEnabled;
    /** HTTP 代理主机；支持 IPv4、IPv6 与域名 */
    private String networkProxyHost;
    /** HTTP 代理端口 */
    private Integer networkProxyPort;
    /** 是否开启 Steam CDN 优选 IP 加速 */
    private Boolean workshopIpEnabled;
    /** 优选 IP 加速模式：auto / manual */
    private String workshopIpMode;
    /** 手动模式固定 IP；空表示未指定 */
    private String workshopFixedIp;
    /** 工坊数据源：laoyutang / zhrradiant，默认 laoyutang */
    private String workshopDataSource;
    /** 工坊 DNS 模式：system / dnspod / alidns / custom，默认 system */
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

    /** 工坊翻译服务商：microsoft / yandex / custom，默认 microsoft */
    private String workshopTranslateProvider;

    /** 源语言：auto 表示自动检测，其余为 WorkshopTranslateLanguageEnum.value */
    private String workshopTranslateSourceLang;

    /** 目标语言：WorkshopTranslateLanguageEnum.value，不能为 auto */
    private String workshopTranslateTargetLang;

    /** 自定义 AI 翻译的 OpenAI 兼容 Base URL */
    private String workshopTranslateCustomBaseUrl;

    /** 自定义 AI 翻译的 API Key；本地 SQLite 保存，不通过接口返回 */
    private String workshopTranslateCustomApiKey;

    /** 自定义 AI 翻译的模型 ID */
    private String workshopTranslateCustomModelId;
}
