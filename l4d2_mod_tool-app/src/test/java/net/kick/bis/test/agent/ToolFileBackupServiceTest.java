package net.kick.bis.test.agent;

/*
 * 文件职责：ToolFileBackupService 写前快照、写后回填、轮次恢复与冲突检测的单元测试。
 * 所属层：app / test.agent。
 * 关键依赖：JUnit 5、@TempDir、Mockito、ReflectionTestUtils、ToolFileBackupService。
 * 说明：使用真实临时文件系统 + 内存仓储，覆盖恢复/删除/冲突/多轮取最早快照等核心路径。
 */

import net.kick.bis.domain.agent.adapter.repository.IAiChatToolBackupRepository;
import net.kick.bis.domain.agent.model.valobj.AiChatFileRestoreResult;
import net.kick.bis.domain.agent.model.valobj.AiChatToolBackupRecord;
import net.kick.bis.domain.agent.service.toolbackup.ToolBackupStatus;
import net.kick.bis.domain.agent.service.toolbackup.ToolFileBackupService;
import net.kick.bis.domain.agent.service.toolbackup.ToolFileBackupService.ToolCallBackup;
import net.kick.bis.domain.agent.service.toolbackup.ToolFileEffectRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * ToolFileBackupService 单元测试。
 */
class ToolFileBackupServiceTest {

    private static final String SESSION = "s1";
    private static final String TOOL = "writeFile";

    @TempDir
    Path tempDir;

    private ToolFileBackupService service;
    private InMemoryBackupRepository repository;
    private ToolFileEffectRegistry registry;
    private Path target;

    @BeforeEach
    void setUp() {
        service = new ToolFileBackupService();
        repository = new InMemoryBackupRepository();
        registry = mock(ToolFileEffectRegistry.class);
        target = tempDir.resolve("target.txt");
        ReflectionTestUtils.setField(service, "aiChatToolBackupRepository", repository);
        ReflectionTestUtils.setField(service, "toolFileEffectRegistry", registry);
        ReflectionTestUtils.setField(service, "backupBaseDir", tempDir.resolve("backups"));
        when(registry.supports(TOOL)).thenReturn(true);
        when(registry.resolve(TOOL, "{}")).thenReturn(List.of(target));
    }

    @Test
    void existingFileSnapshotIsRestoredAfterModification() throws IOException {
        write(target, "v0");
        ToolCallBackup handle = service.prepare(SESSION, "t1", TOOL, "{}");
        assertFalse(handle.isNoop());
        write(target, "v1");
        service.complete(handle, null);

        AiChatToolBackupRecord saved = repository.records.get(0);
        assertEquals(ToolBackupStatus.APPLIED, saved.getStatus());
        assertNotNull(saved.getAfterSha256());
        assertTrue(Files.exists(tempDir.resolve("backups").resolve(saved.getBackupRelPath())));

        AiChatFileRestoreResult result = service.restoreForRemovedTurns(SESSION, List.of("t1"));

        assertEquals("v0", Files.readString(target));
        assertEquals(1, result.getRestoredCount());
        assertEquals(0, result.getSkippedCount());
        assertEquals(ToolBackupStatus.RESTORED, saved.getStatus());
    }

    @Test
    void newFileCreatedByToolIsDeletedOnRestore() throws IOException {
        ToolCallBackup handle = service.prepare(SESSION, "t1", TOOL, "{}");
        assertTrue(repository.records.get(0).getExistedBefore() == false);
        write(target, "new-content");
        service.complete(handle, null);

        AiChatFileRestoreResult result = service.restoreForRemovedTurns(SESSION, List.of("t1"));

        assertEquals(1, result.getDeletedCount());
        assertFalse(Files.exists(target));
    }

    @Test
    void fileModifiedAfterToolIsSkippedAsConflict() throws IOException {
        write(target, "v0");
        ToolCallBackup handle = service.prepare(SESSION, "t1", TOOL, "{}");
        write(target, "v1");
        service.complete(handle, null);
        write(target, "external-change");

        AiChatFileRestoreResult result = service.restoreForRemovedTurns(SESSION, List.of("t1"));

        assertEquals(1, result.getSkippedCount());
        assertEquals(0, result.getRestoredCount());
        assertEquals(1, result.getConflicts().size());
        assertEquals(target.toAbsolutePath().normalize().toString(), result.getConflicts().get(0).getPath());
        assertEquals("external-change", Files.readString(target));
        assertEquals(ToolBackupStatus.SKIPPED_CONFLICT, repository.records.get(0).getStatus());
    }

    @Test
    void sameTurnReusesFirstSnapshotAcrossMultipleWrites() throws IOException {
        write(target, "v0");
        ToolCallBackup first = service.prepare(SESSION, "t1", TOOL, "{}");
        write(target, "v1");
        service.complete(first, null);
        ToolCallBackup second = service.prepare(SESSION, "t1", TOOL, "{}");
        write(target, "v2");
        service.complete(second, null);

        assertEquals(1, repository.records.size());
        AiChatFileRestoreResult result = service.restoreForRemovedTurns(SESSION, List.of("t1"));

        assertEquals("v0", Files.readString(target));
        assertEquals(1, result.getRestoredCount());
    }

    @Test
    void multiTurnRestoreUsesEarliestSnapshotAndLatestAfterHash() throws IOException {
        write(target, "v0");
        ToolCallBackup h1 = service.prepare(SESSION, "t1", TOOL, "{}");
        write(target, "v1");
        service.complete(h1, null);
        ToolCallBackup h2 = service.prepare(SESSION, "t2", TOOL, "{}");
        write(target, "v2");
        service.complete(h2, null);

        AiChatFileRestoreResult result = service.restoreForRemovedTurns(SESSION, List.of("t1", "t2"));

        assertEquals(0, result.getSkippedCount());
        assertEquals(1, result.getRestoredCount());
        assertEquals("v0", Files.readString(target));
        assertEquals(2, repository.records.size());
    }

    @Test
    void partialToolFailureMarksPartialAndRestoreStillWorks() throws IOException {
        write(target, "v0");
        ToolCallBackup handle = service.prepare(SESSION, "t1", TOOL, "{}");
        write(target, "half-written");
        service.complete(handle, new IllegalStateException("boom"));

        AiChatToolBackupRecord saved = repository.records.get(0);
        assertEquals(ToolBackupStatus.PARTIAL, saved.getStatus());
        assertEquals("IllegalStateException: boom", saved.getErrorMessage());

        AiChatFileRestoreResult result = service.restoreForRemovedTurns(SESSION, List.of("t1"));
        assertEquals("v0", Files.readString(target));
        assertEquals(1, result.getRestoredCount());
    }

    @Test
    void cleanupSessionBackupsDeletesSessionDirectory() throws IOException {
        write(target, "v0");
        ToolCallBackup handle = service.prepare(SESSION, "t1", TOOL, "{}");
        write(target, "v1");
        service.complete(handle, null);
        Path sessionDir = tempDir.resolve("backups").resolve(SESSION);
        assertTrue(Files.exists(sessionDir));

        service.cleanupSessionBackups(SESSION);

        assertFalse(Files.exists(sessionDir));
    }

    private static void write(Path path, String content) throws IOException {
        Files.writeString(path, content, StandardCharsets.UTF_8);
    }

    /** 内存仓储实现：模拟 ai_chat_tool_backup 表读写，避免单元测试依赖 SQLite */
    private static class InMemoryBackupRepository implements IAiChatToolBackupRepository {

        private final List<AiChatToolBackupRecord> records = new ArrayList<>();
        private final Map<String, Integer> orderCounter = new HashMap<>();
        private long clock = 0;

        @Override
        public void create(AiChatToolBackupRecord record) {
            records.add(record);
        }

        @Override
        public AiChatToolBackupRecord findByTurnIdAndTargetPath(String turnId, String targetPath) {
            return records.stream()
                    .filter(r -> turnId.equals(r.getTurnId()) && targetPath.equals(r.getTargetPath()))
                    .findFirst()
                    .orElse(null);
        }

        @Override
        public int nextToolCallOrder(String turnId) {
            int next = orderCounter.merge(turnId, 1, Integer::sum);
            return next;
        }

        @Override
        public void updateAfter(String id, String afterSha256, Long afterSize, Boolean afterExisted,
                                 String status, String errorMessage) {
            for (AiChatToolBackupRecord r : records) {
                if (id.equals(r.getId())) {
                    r.setAfterSha256(afterSha256);
                    r.setAfterSize(afterSize);
                    r.setAfterExisted(afterExisted);
                    r.setStatus(status);
                    r.setErrorMessage(errorMessage);
                    return;
                }
            }
        }

        @Override
        public void updateMetadataAfter(String id, String metadataAfterJson, String status, String errorMessage) {
            for (AiChatToolBackupRecord r : records) {
                if (id.equals(r.getId())) {
                    r.setMetadataAfterJson(metadataAfterJson);
                    r.setStatus(status);
                    r.setErrorMessage(errorMessage);
                    return;
                }
            }
        }

        @Override
        public List<AiChatToolBackupRecord> listByTurnIds(List<String> turnIds) {
            List<AiChatToolBackupRecord> result = new ArrayList<>();
            for (AiChatToolBackupRecord r : records) {
                if (turnIds.contains(r.getTurnId())) {
                    result.add(r);
                }
            }
            result.sort(Comparator.comparingInt(records::indexOf));
            return result;
        }

        @Override
        public void updateRestore(String id, String status, String errorMessage, LocalDateTime restoreTime) {
            for (AiChatToolBackupRecord r : records) {
                if (id.equals(r.getId())) {
                    r.setStatus(status);
                    r.setErrorMessage(errorMessage);
                    r.setRestoreTime(restoreTime);
                    return;
                }
            }
        }
    }
}