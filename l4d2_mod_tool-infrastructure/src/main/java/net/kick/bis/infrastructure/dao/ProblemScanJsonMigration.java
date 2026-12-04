package net.kick.bis.infrastructure.dao;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.problemScan.adapter.repository.IProblemScanRepository;
import net.kick.bis.domain.problemScan.model.aggregate.ProblemScanSession;
import net.kick.bis.domain.problemScan.model.entity.ProblemScanItem;
import net.kick.bis.types.enums.ProblemScanStatusEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * 一次性迁移：把旧的 ~/.l4d2-mod-tool/problem_scan.json 导入排查会话表。
 *
 * <p>仅在会话表为空且旧文件存在时执行；成功后把旧文件改名为 problem_scan.json.bak。
 * 迁移失败只记日志并保留原文件，不阻断应用启动。
 *
 * <p>旧 JSON 的字段结构与聚合根不同（聚合根没有无参构造器、也不允许外部直接赋值），
 * 因此用一个只在本类使用的反序列化模型承接，再转换成聚合根。
 */
@Slf4j
@Component
@Order(4)
public class ProblemScanJsonMigration implements ApplicationRunner {

    @Autowired
    private IProblemScanRepository problemScanRepository;

    @Override
    public void run(ApplicationArguments args) {
        Path jsonPath = Paths.get(System.getProperty("user.home"), ".l4d2-mod-tool", "problem_scan.json");
        if (!Files.exists(jsonPath)) {
            return;
        }
        if (!problemScanRepository.isEmpty()) {
            log.info("problem_scan 已有数据，跳过 problem_scan.json 迁移");
            return;
        }
        try {
            LegacySession legacy = LegacySession.read(jsonPath);
            if (legacy != null) {
                problemScanRepository.save(legacy.toAggregate());
            }
            Path backup = jsonPath.resolveSibling("problem_scan.json.bak");
            Files.move(jsonPath, backup, StandardCopyOption.REPLACE_EXISTING);
            log.info("已迁移问题排查会话到 SQLite，原文件备份为 {}", backup.getFileName());
        } catch (Exception e) {
            log.error("problem_scan.json 迁移失败，保留原文件: {}", jsonPath, e);
        }
    }

    /** 旧 JSON 的会话结构，字段名与磁盘契约一致；迁移完成后不再使用 */
    @lombok.Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LegacySession {
        private String status;
        private String rootDir;
        private int round;
        private List<LegacyItem> originalEnabled;
        private List<LegacyItem> currentCandidates;
        private List<LegacyItem> currentDisabled;
        private List<LegacyItem> currentEnabled;
        private List<LegacyItem> appliedDisabled;
        private LegacyItem suspiciousMod;
        private String startedAt;
        private String updatedAt;
        private String message;

        /** 读取旧 JSON 文件 */
        static LegacySession read(Path path) throws java.io.IOException {
            return new com.fasterxml.jackson.databind.ObjectMapper()
                    .findAndRegisterModules()
                    .readValue(path.toFile(), LegacySession.class);
        }

        /** 转成聚合根；未知 status 按 NONE 处理，避免历史脏数据阻断迁移 */
        ProblemScanSession toAggregate() {
            return ProblemScanSession.restore(
                    parseStatus(status),
                    rootDir,
                    round,
                    items(originalEnabled),
                    items(currentCandidates),
                    items(currentDisabled),
                    items(currentEnabled),
                    items(appliedDisabled),
                    suspiciousMod == null ? null : suspiciousMod.toEntity(),
                    startedAt,
                    updatedAt,
                    message);
        }

        private static List<ProblemScanItem> items(List<LegacyItem> source) {
            List<ProblemScanItem> result = new ArrayList<>();
            if (source == null) {
                return result;
            }
            for (LegacyItem item : source) {
                if (item != null && item.name != null) {
                    result.add(item.toEntity());
                }
            }
            return result;
        }

        private static ProblemScanStatusEnum parseStatus(String value) {
            if (value == null || value.isBlank()) {
                return ProblemScanStatusEnum.NONE;
            }
            try {
                return ProblemScanStatusEnum.fromValue(value);
            } catch (IllegalArgumentException e) {
                log.warn("problem_scan.json 中 status 未知，按 NONE 处理: {}", value);
                return ProblemScanStatusEnum.NONE;
            }
        }
    }

    /** 旧 JSON 的条目结构 */
    @lombok.Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class LegacyItem {
        private String name;
        private String path;
        private Long size;
        private Long lastModified;
        private String title;
        private String primaryTag;
        private List<String> secondaryTags;

        ProblemScanItem toEntity() {
            return new ProblemScanItem(name, path, size, lastModified, title, primaryTag, secondaryTags);
        }
    }
}
