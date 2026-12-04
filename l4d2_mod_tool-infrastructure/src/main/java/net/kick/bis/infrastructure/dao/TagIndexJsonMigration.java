package net.kick.bis.infrastructure.dao;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.tagIndexStore.model.valobj.TagEntry;
import net.kick.bis.domain.tagIndexStore.adapter.repository.ITagIndexRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Map;

/**
 * 一次性迁移：把旧的 ~/.l4d2-mod-tool/tags.json 导入 mod_tag 表。
 *
 * <p>仅在表为空且旧文件存在时执行；成功后把旧文件改名为 tags.json.bak。
 * 迁移失败只记日志并保留原文件，不阻断应用启动。
 */
@Slf4j
@Component
@Order(1)
public class TagIndexJsonMigration implements ApplicationRunner {

    @Autowired
    private ITagIndexRepository tagIndexRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Override
    public void run(ApplicationArguments args) {
        Path jsonPath = Paths.get(System.getProperty("user.home"), ".l4d2-mod-tool", "tags.json");
        if (!Files.exists(jsonPath)) {
            return;
        }
        if (!tagIndexRepository.isEmpty()) {
            log.info("mod_tag 已有数据，跳过 tags.json 迁移");
            return;
        }
        try {
            Map<String, TagEntry> loaded = objectMapper.readValue(jsonPath.toFile(),
                    new TypeReference<Map<String, TagEntry>>() {
                    });
            int count = 0;
            if (loaded != null) {
                for (Map.Entry<String, TagEntry> item : loaded.entrySet()) {
                    if (item.getValue() != null) {
                        tagIndexRepository.upsert(item.getKey(), item.getValue());
                        count++;
                    }
                }
            }
            Path backup = jsonPath.resolveSibling("tags.json.bak");
            Files.move(jsonPath, backup, StandardCopyOption.REPLACE_EXISTING);
            log.info("已迁移 {} 条标签到 SQLite，原文件备份为 {}", count, backup.getFileName());
        } catch (Exception e) {
            log.error("tags.json 迁移失败，保留原文件: {}", jsonPath, e);
        }
    }
}
