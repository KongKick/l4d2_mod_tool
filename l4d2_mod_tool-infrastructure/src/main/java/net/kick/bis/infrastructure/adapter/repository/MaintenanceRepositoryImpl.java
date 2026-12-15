package net.kick.bis.infrastructure.adapter.repository;

/*
 * 文件职责：数据清理的数据库实现：统计并物理删除逻辑删除行、压缩数据库。
 * 所属层：infrastructure 适配器层，实现 domain.maintenance 的 IMaintenanceRepository。
 * 关键依赖：JdbcTemplate、DataDirs（数据库文件位置）。
 * 数据来源/去向：直接读写 SQLite 业务表；VACUUM 需要独占锁，执行期间短暂阻塞其它写入。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.maintenance.adapter.repository.IMaintenanceRepository;
import net.kick.bis.types.common.DataDirs;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 数据清理的数据库实现。
 *
 * <p>业务表统一用 {@code deleted} 标记逻辑删除，物理清除后只剩 VACUUM 才能让文件变小。
 * schema_version 是纯技术表，不参与清理。
 *
 * <p>生命周期：Spring 单例（@Component），无内存状态。
 * 线程安全：JdbcTemplate 线程安全；VACUUM 期间持有库锁，属于预期行为。
 */
@Slf4j
@Component
public class MaintenanceRepositoryImpl implements IMaintenanceRepository {

    /** 带逻辑删除列的业务表；新增业务表时同步加进来 */
    private static final List<String> CLEANABLE_TABLES = List.of(
            "mod_tag", "mod_tag_secondary", "app_config", "server", "recent_server",
            "problem_scan_session", "problem_scan_item", "mod_meta", "snapshot",
            "recycle_item", "mod_identity", "download_task", "watch_later");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Override
    public Map<String, Long> countLogicalDeletedByTable() {
        Map<String, Long> result = new LinkedHashMap<>();
        for (String table : CLEANABLE_TABLES) {
            try {
                Long count = jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM " + table + " WHERE deleted = 1", Long.class);
                if (count != null && count > 0) {
                    result.put(table, count);
                }
            } catch (Exception e) {
                // 表不存在或结构异常：跳过该表，不影响其它表统计
                log.debug("统计逻辑删除行失败: {}", table, e);
            }
        }
        return result;
    }

    @Override
    public int purgeLogicalDeleted() {
        int removed = 0;
        for (String table : CLEANABLE_TABLES) {
            try {
                removed += jdbcTemplate.update("DELETE FROM " + table + " WHERE deleted = 1");
            } catch (Exception e) {
                log.warn("清除逻辑删除行失败: {}", table, e);
            }
        }
        return removed;
    }

    @Override
    public long compact() {
        long before = databaseBytes();
        try {
            jdbcTemplate.execute("VACUUM");
        } catch (Exception e) {
            // VACUUM 失败不影响删除效果，只是文件不会立即变小
            log.warn("压缩数据库失败", e);
        }
        return before;
    }

    @Override
    public long databaseBytes() {
        try {
            return Files.isRegularFile(DataDirs.databaseFile()) ? Files.size(DataDirs.databaseFile()) : 0L;
        } catch (IOException e) {
            return 0L;
        }
    }

    @Override
    public List<String> tables() {
        return new ArrayList<>(CLEANABLE_TABLES);
    }
}
