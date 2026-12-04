package net.kick.bis.domain.cfgStore.model.valobj;

import lombok.Data;

/** 应用配置（对应 SQLite 的 app_config 表），目前有 addons 目录与回收站保留天数两项。 */
@Data
public class Config {
    /** L4D2 addons 目录 */
    private String addonDir;
    /** 回收站自动清理保留天数：0 表示永不自动清理 */
    private Integer recycleRetentionDays;
}
