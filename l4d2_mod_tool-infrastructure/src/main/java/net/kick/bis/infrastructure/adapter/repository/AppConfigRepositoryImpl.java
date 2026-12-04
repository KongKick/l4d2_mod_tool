package net.kick.bis.infrastructure.adapter.repository;

import net.kick.bis.domain.cfgStore.adapter.repository.IAppConfigRepository;
import net.kick.bis.infrastructure.dao.mapper.AppConfigMapper;
import net.kick.bis.infrastructure.dao.po.AppConfigPO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 应用配置仓储的 SQLite 实现。
 *
 * <p>写入走 SQLite 的 ON CONFLICT UPSERT，逻辑删除后的配置再次保存会恢复原行；
 * 空值统一存为空串，保证配置可以被清空。
 */
@Component
public class AppConfigRepositoryImpl implements IAppConfigRepository {

    @Autowired
    private AppConfigMapper appConfigMapper;

    @Override
    public String find(String key) {
        AppConfigPO po = appConfigMapper.selectById(key);
        if (po == null) {
            return null;
        }
        String value = po.getConfigValue();
        return value == null || value.isEmpty() ? null : value;
    }

    @Override
    public void upsert(String key, String value) {
        LocalDateTime now = LocalDateTime.now();
        appConfigMapper.upsert(AppConfigPO.builder()
                .configKey(key)
                .configValue(value == null ? "" : value)
                .createTime(now)
                .updateTime(now)
                .build());
    }

    @Override
    public boolean isEmpty() {
        return appConfigMapper.selectCount(null) == 0;
    }
}
