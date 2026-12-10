package net.kick.bis.domain.cfgStore.service;

import net.kick.bis.domain.cfgStore.model.valobj.Config;

public interface IConfigStore {

    /** app_config 表中 addons 目录配置项的键名 */
    String KEY_ADDON_DIR = "addon_dir";

    /** app_config 表中回收站自动清理保留天数的键名（0 表示永不清理） */
    String KEY_RECYCLE_RETENTION_DAYS = "recycle_retention_days";

    /** app_config 表中 Steam CDN 优选 IP 总开关的键名（true / false） */
    String KEY_WORKSHOP_IP_ENABLED = "workshop_ip_enabled";

    /** app_config 表中优选 IP 加速模式的键名（auto / manual） */
    String KEY_WORKSHOP_IP_MODE = "workshop_ip_mode";

    /** app_config 表中手动模式固定 IP 的键名 */
    String KEY_WORKSHOP_FIXED_IP = "workshop_fixed_ip";

    /** app_config 表中工坊数据源的键名（laoyutang / zhrradiant） */
    String KEY_WORKSHOP_DATA_SOURCE = "workshop_data_source";

    /** app_config 表中工坊 DNS 模式的键名（system / dnspod / alidns / custom） */
    String KEY_WORKSHOP_DNS_MODE = "workshop_dns_mode";

    /** app_config 表中自定义工坊 DNS 地址的键名 */
    String KEY_WORKSHOP_DNS_CUSTOM_ADDRESS = "workshop_dns_custom_address";

    /**
     * 读取当前配置。
     *
     * @return 新建的 Config 对象，永不为 null；未配置的字段为 null
     * 副作用：只读 app_config 表
     */
    Config get();

    /**
     * 保存配置（只覆盖显式提供的字段，未涉及的键保持不变）。
     *
     * @param config 新配置，null 抛 IllegalArgumentException；字段为 null 表示不修改该项
     * @throws IllegalStateException 数据库写入失败
     * 副作用：写入或更新 app_config 表中的配置行
     */
    void save(Config config);
}
