package net.kick.bis.domain.cfgStore.service;

/*
 * 文件职责：本地工具配置的领域服务，读写 SQLite 的 app_config 表（通过 IAppConfigRepository）。
 * 所属层：领域服务层（domain.cfgStore）。
 * 关键依赖：IAppConfigRepository（infrastructure 实现，SQLite + MyBatis-Plus）。
 * 数据流：Controller -> get/save -> Repository -> app_config 表；配置以键值对存储，目前只有 addons 目录一项。
 */

import net.kick.bis.domain.cfgStore.model.valobj.Config;
import net.kick.bis.domain.cfgStore.adapter.repository.IAppConfigRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 本地工具配置：目前只有 addons 目录一项。
 *
 * <p>生命周期：Spring 单例（@Service），不缓存配置，每次读写直接访问 SQLite。
 * 线程安全：单次读写由 SQLite 连接（单连接池）串行化；get 每次返回新建的 Config，调用方修改不会影响库。
 *
 * <p>持有的可变状态：无。
 */
@Service
public class ToolConfigStore implements IConfigStore {

    @Autowired
    private IAppConfigRepository appConfigRepository;

    /**
     * 读取当前配置。
     *
     * @return 新建的 Config 对象，永不为 null；未配置的字段为 null
     * 副作用：只读 app_config 表
     */
    @Override
    public Config get() {
        Config config = new Config();
        config.setAddonDir(appConfigRepository.find(KEY_ADDON_DIR));
        config.setRecycleRetentionDays(parseDays(appConfigRepository.find(KEY_RECYCLE_RETENTION_DAYS)));
        return config;
    }

    /**
     * 保存配置（只覆盖本类已知的配置项，未涉及的键保持不变）。
     *
     * @param config 新配置，null 抛 IllegalArgumentException
     * @throws IllegalStateException 数据库写入失败
     * 副作用：写入或更新 app_config 表中的配置行
     */
    @Override
    public void save(Config config) {
        if (config == null) {
            throw new IllegalArgumentException("配置不能为空");
        }
        // 只写入显式提供的字段：保存保留天数时不能把 addons 目录清空
        if (config.getAddonDir() != null) {
            appConfigRepository.upsert(KEY_ADDON_DIR, config.getAddonDir());
        }
        if (config.getRecycleRetentionDays() != null) {
            appConfigRepository.upsert(KEY_RECYCLE_RETENTION_DAYS,
                    String.valueOf(Math.max(0, config.getRecycleRetentionDays())));
        }
    }

    /** 解析保留天数；缺失或非法按 0（永不清理）处理 */
    private Integer parseDays(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try {
            return Math.max(0, Integer.parseInt(value.trim()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
