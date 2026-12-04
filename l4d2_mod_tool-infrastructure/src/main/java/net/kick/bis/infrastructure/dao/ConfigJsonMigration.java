package net.kick.bis.infrastructure.dao;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.cfgStore.model.valobj.Config;
import net.kick.bis.domain.cfgStore.adapter.repository.IAppConfigRepository;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * 一次性迁移：把旧的 ~/.l4d2-mod-tool/config.json 导入 app_config 表。
 *
 * <p>仅在表为空且旧文件存在时执行；成功后把旧文件改名为 config.json.bak。
 * 迁移失败只记日志并保留原文件，不阻断应用启动。
 */
@Slf4j
@Component
@Order(2)
public class ConfigJsonMigration implements ApplicationRunner {

    @Autowired
    private IAppConfigRepository appConfigRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Override
    public void run(ApplicationArguments args) {
        Path jsonPath = Paths.get(System.getProperty("user.home"), ".l4d2-mod-tool", "config.json");
        if (!Files.exists(jsonPath)) {
            return;
        }
        if (!appConfigRepository.isEmpty()) {
            log.info("app_config 已有数据，跳过 config.json 迁移");
            return;
        }
        try {
            Config config = objectMapper.readValue(jsonPath.toFile(), Config.class);
            if (config != null && config.getAddonDir() != null && !config.getAddonDir().isBlank()) {
                appConfigRepository.upsert(IConfigStore.KEY_ADDON_DIR, config.getAddonDir());
            }
            Path backup = jsonPath.resolveSibling("config.json.bak");
            Files.move(jsonPath, backup, StandardCopyOption.REPLACE_EXISTING);
            log.info("已迁移配置到 SQLite，原文件备份为 {}", backup.getFileName());
        } catch (Exception e) {
            log.error("config.json 迁移失败，保留原文件: {}", jsonPath, e);
        }
    }
}
