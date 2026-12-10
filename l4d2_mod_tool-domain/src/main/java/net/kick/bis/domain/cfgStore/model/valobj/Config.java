package net.kick.bis.domain.cfgStore.model.valobj;

import lombok.Data;

/** 应用配置（对应 SQLite 的 app_config 表），包含 addons 目录、回收站保留天数、网络加速、工坊数据源与工坊 DNS。 */
@Data
public class Config {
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
    /** 工坊数据源：laoyutang / zhrradiant，默认 laoyutang */
    private String workshopDataSource;
    /** 工坊 DNS 模式：system / dnspod / alidns / custom，默认 system */
    private String workshopDnsMode;
    /** 自定义工坊 DNS 地址；仅 custom 模式使用 */
    private String workshopDnsCustomAddress;
}
