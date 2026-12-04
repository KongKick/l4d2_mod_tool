package net.kick.bis.infrastructure.dao;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.server.model.valobj.RecentServer;
import net.kick.bis.domain.server.model.valobj.SavedServer;
import net.kick.bis.domain.server.model.valobj.ServerStorage;
import net.kick.bis.domain.server.adapter.repository.IServerRepository;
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
 * 一次性迁移：把旧的 ~/.l4d2-mod-tool/servers.json 导入 server / recent_server 表。
 *
 * <p>仅在两张表都为空且旧文件存在时执行；成功后把旧文件改名为 servers.json.bak。
 * 迁移失败只记日志并保留原文件，不阻断应用启动。
 */
@Slf4j
@Component
@Order(3)
public class ServerJsonMigration implements ApplicationRunner {

    @Autowired
    private IServerRepository serverRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Override
    public void run(ApplicationArguments args) {
        Path jsonPath = Paths.get(System.getProperty("user.home"), ".l4d2-mod-tool", "servers.json");
        if (!Files.exists(jsonPath)) {
            return;
        }
        if (!serverRepository.isEmpty()) {
            log.info("server / recent_server 已有数据，跳过 servers.json 迁移");
            return;
        }
        try {
            ServerStorage storage = objectMapper.readValue(jsonPath.toFile(), ServerStorage.class);
            int savedCount = 0;
            int recentCount = 0;
            if (storage != null) {
                if (storage.getServers() != null) {
                    for (SavedServer server : storage.getServers()) {
                        if (server != null && server.getId() != null) {
                            serverRepository.upsertServer(server);
                            savedCount++;
                        }
                    }
                }
                if (storage.getRecent() != null) {
                    for (RecentServer recent : storage.getRecent()) {
                        if (recent != null && recent.getAddress() != null) {
                            serverRepository.upsertRecent(recent);
                            recentCount++;
                        }
                    }
                }
            }
            Path backup = jsonPath.resolveSibling("servers.json.bak");
            Files.move(jsonPath, backup, StandardCopyOption.REPLACE_EXISTING);
            log.info("已迁移 {} 条收藏、{} 条最近连接到 SQLite，原文件备份为 {}",
                    savedCount, recentCount, backup.getFileName());
        } catch (Exception e) {
            log.error("servers.json 迁移失败，保留原文件: {}", jsonPath, e);
        }
    }
}
