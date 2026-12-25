package net.kick.bis.test.agent;

/*
 * 文件职责：Step 3.5.2 / 3.5.3 复杂工具备份（移动/重命名/目录差异新建文件/元数据补偿/不可逆标记）单元测试。
 * 所属层：app / test.agent。
 * 关键依赖：JUnit 5、@TempDir、Mockito、ReflectionTestUtils。
 */

import net.kick.bis.domain.agent.adapter.repository.IAiChatToolBackupRepository;
import net.kick.bis.domain.agent.model.valobj.AiChatFileRestoreResult;
import net.kick.bis.domain.agent.model.valobj.AiChatToolBackupRecord;
import net.kick.bis.domain.agent.service.toolbackup.ToolBackupEffectKind;
import net.kick.bis.domain.agent.service.toolbackup.ToolBackupStatus;
import net.kick.bis.domain.agent.service.toolbackup.ToolFileBackupService;
import net.kick.bis.domain.agent.service.toolbackup.ToolFileBackupService.ToolCallBackup;
import net.kick.bis.domain.agent.service.toolbackup.ToolFileEffectRegistry;
import net.kick.bis.domain.agent.service.toolbackup.ToolMetadataBackupService;
import net.kick.bis.domain.mod.adapter.repository.IModIdentityRepository;
import net.kick.bis.domain.mod.adapter.repository.IModMetaRepository;
import net.kick.bis.domain.mod.model.valobj.ModIdentity;
import net.kick.bis.domain.mod.model.valobj.ModMeta;
import net.kick.bis.domain.mod.model.valobj.ModMetaCache;
import net.kick.bis.domain.recycle.adapter.repository.IRecycleItemRepository;
import net.kick.bis.domain.recycle.model.valobj.RecycleItemSummary;
import net.kick.bis.domain.snapshot.adapter.repository.ISnapshotIndexRepository;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotSummary;
import net.kick.bis.domain.tagIndexStore.model.valobj.TagEntry;
import net.kick.bis.domain.tagIndexStore.service.ITagIndexStore;
import net.kick.bis.types.enums.RecycleKindEnum;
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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 复杂工具备份与元数据补偿测试。
 */
class ToolComplexBackupTest {

    private static final String SESSION = "s1";

    @TempDir
    Path tempDir;

    private ToolFileBackupService fileService;
    private StubBackupRepository repository;
    private ToolFileEffectRegistry registry;
    private ToolMetadataBackupService metadataService;

    @BeforeEach
    void setUp() {
        fileService = new ToolFileBackupService();
        repository = new StubBackupRepository();
        registry = mock(ToolFileEffectRegistry.class);
        metadataService = mock(ToolMetadataBackupService.class);
        ReflectionTestUtils.setField(fileService, "aiChatToolBackupRepository", repository);
        ReflectionTestUtils.setField(fileService, "toolFileEffectRegistry", registry);
        ReflectionTestUtils.setField(fileService, "toolMetadataBackupService", metadataService);
        ReflectionTestUtils.setField(fileService, "backupBaseDir", tempDir.resolve("backups"));
    }

    @Test
    void movedSourceAndCreatedTargetAreRestoredAndDeleted() throws IOException {
        Path addons = tempDir.resolve("addons");
        Files.createDirectories(addons);
        Path source = addons.resolve("old.vpk");
        Path target = addons.resolve("new.vpk");
        write(source, "mod-content");
        String input = "{\"fileName\":\"old.vpk\",\"newFileName\":\"new.vpk\"}";

        when(registry.supports("renameMod")).thenReturn(true);
        when(registry.requiresMetadataSnapshot("renameMod")).thenReturn(false);
        when(registry.resolve("renameMod", input)).thenReturn(List.of(source, target));

        ToolCallBackup handle = fileService.prepare(SESSION, "t1", "renameMod", input);
        Files.move(source, target);
        fileService.complete(handle, null);

        AiChatToolBackupRecord sourceRecord = repository.findByTurnIdAndTargetPath("t1", source.toString());
        AiChatToolBackupRecord targetRecord = repository.findByTurnIdAndTargetPath("t1", target.toString());
        assertNotNull(sourceRecord);
        assertNotNull(targetRecord);
        assertTrue(sourceRecord.getExistedBefore());
        assertEquals(Boolean.FALSE, sourceRecord.getAfterExisted());
        assertFalse(targetRecord.getExistedBefore());
        assertEquals(Boolean.TRUE, targetRecord.getAfterExisted());

        AiChatFileRestoreResult result = fileService.restoreForRemovedTurns(SESSION, List.of("t1"));

        assertEquals(1, result.getRestoredCount());
        assertEquals(1, result.getDeletedCount());
        assertEquals(0, result.getSkippedCount());
        assertEquals(0, result.getFailedCount());
        assertTrue(Files.exists(source));
        assertEquals("mod-content", Files.readString(source));
        assertFalse(Files.exists(target));
    }

    @Test
    void directoryDiffDiscoversNewlyCreatedExtraFileAndMetadataIsCaptured() throws IOException {
        Path addons = tempDir.resolve("addons");
        Files.createDirectories(addons);
        Path targetDir = tempDir.resolve("target");
        Files.createDirectories(targetDir);
        Path source = addons.resolve("source.vpk");
        Path movedTarget = targetDir.resolve("source.vpk");
        Path extra = targetDir.resolve("extra.txt");
        write(source, "mod-content");
        String input = "{\"fileNames\":[\"source.vpk\"],\"targetDir\":\"" + targetDir + "\"}";

        when(registry.supports("moveModsToDirectory")).thenReturn(true);
        when(registry.requiresMetadataSnapshot("moveModsToDirectory")).thenReturn(true);
        when(registry.resolve("moveModsToDirectory", input)).thenReturn(List.of(source, movedTarget));
        when(registry.watchDirectories("moveModsToDirectory", input)).thenReturn(List.of(addons, targetDir));
        when(metadataService.capture(eq("moveModsToDirectory"), eq(input), anyList())).thenReturn("{\"before\":1}");
        when(metadataService.captureAfter(eq("{\"before\":1}"), anyList())).thenReturn("{\"after\":1}");
        when(metadataService.restore(anyString(), anyString()))
                .thenReturn(new ToolMetadataBackupService.MetadataRestoreOutcome());

        ToolCallBackup handle = fileService.prepare(SESSION, "t1", "moveModsToDirectory", input);
        Files.move(source, movedTarget);
        write(extra, "new-extra");

        fileService.complete(handle, null);

        AiChatToolBackupRecord extraRecord = repository.findByTurnIdAndTargetPath("t1", extra.toString());
        assertNotNull(extraRecord);
        assertEquals(ToolBackupEffectKind.FILE, extraRecord.getEffectKind());
        assertFalse(extraRecord.getExistedBefore());
        assertEquals(Boolean.TRUE, extraRecord.getAfterExisted());
        verify(metadataService).captureAfter(eq("{\"before\":1}"), anyList());

        AiChatFileRestoreResult result = fileService.restoreForRemovedTurns(SESSION, List.of("t1"));

        assertEquals(1, result.getRestoredCount());
        assertEquals(2, result.getDeletedCount());
        assertTrue(Files.exists(source));
        assertFalse(Files.exists(movedTarget));
        assertFalse(Files.exists(extra));
        verify(metadataService).restore("{\"before\":1}", "{\"after\":1}");
    }

    @Test
    void metadataSnapshotRestoresTagsMetaIdentityAndRecycleIndexes() {
        ToolMetadataBackupService service = new ToolMetadataBackupService();
        ITagIndexStore tagStore = mock(ITagIndexStore.class);
        IModMetaRepository metaRepo = mock(IModMetaRepository.class);
        IModIdentityRepository identityRepo = mock(IModIdentityRepository.class);
        IRecycleItemRepository recycleRepo = mock(IRecycleItemRepository.class);
        ISnapshotIndexRepository snapshotRepo = mock(ISnapshotIndexRepository.class);
        ReflectionTestUtils.setField(service, "tagIndexStore", tagStore);
        ReflectionTestUtils.setField(service, "modMetaRepository", metaRepo);
        ReflectionTestUtils.setField(service, "modIdentityRepository", identityRepo);
        ReflectionTestUtils.setField(service, "recycleItemRepository", recycleRepo);
        ReflectionTestUtils.setField(service, "snapshotIndexRepository", snapshotRepo);
        ReflectionTestUtils.setField(service, "objectMapper", new com.fasterxml.jackson.databind.ObjectMapper());

        Path vpk = tempDir.resolve("addons").resolve("a.vpk").toAbsolutePath().normalize();
        Path createdVpk = tempDir.resolve("addons").resolve("fresh.vpk").toAbsolutePath().normalize();
        TagEntry tag = new TagEntry();
        tag.setPrimaryTag("old-primary");
        tag.setSecondaryTags(new ArrayList<>(List.of("old-sub")));
        tag.setHidden(true);
        when(tagStore.get("a.vpk")).thenReturn(tag);

        ModMeta meta = ModMeta.fromStored(10L, 20L, 1, 3, "old-primary", List.of("old-sub"),
                "Title", "Author", "1.0", "Desc", null);
        when(metaRepo.findMeta(List.of("a.vpk")))
                .thenReturn(List.of(new ModMetaCache("a.vpk", vpk.toString(), meta, true)));

        ModIdentity identity = new ModIdentity("file-key", "a.vpk", vpk.toString(), 10L, 20L, 30L);
        ModIdentity createdIdentity = new ModIdentity("file-key-2", "fresh.vpk", createdVpk.toString(), 5L, 6L, 7L);
        when(identityRepo.findAll()).thenReturn(List.of(identity), List.of(identity, createdIdentity));

        RecycleItemSummary existedRecycle = RecycleItemSummary.builder()
                .id("r1").kind(RecycleKindEnum.MOD).title("a.vpk").originalName("a.vpk")
                .originalPath(vpk.toString()).originalLocation("root").originalRoot(vpk.getParent().toString())
                .sizeBytes(10).fileCount(1).payloadDir(tempDir.resolve("recycle/r1").toString())
                .deletedAt("2026-12-24T00:00:00").build();
        RecycleItemSummary createdRecycle = RecycleItemSummary.builder()
                .id("r-new").kind(RecycleKindEnum.SNAPSHOT).title("snap").build();
        when(recycleRepo.findAll()).thenReturn(List.of(existedRecycle), List.of(existedRecycle, createdRecycle));

        SnapshotSummary createdSnapshot = new SnapshotSummary();
        createdSnapshot.setId("snap-new");
        when(snapshotRepo.findAll()).thenReturn(List.of(), List.of(createdSnapshot));

        String before = service.capture("restoreRecycleItems", "{\"ids\":[\"r1\"]}", List.of(vpk));

        // 工具执行后新增了一个回收站条目、一个快照索引行和一个新文件
        String after = service.captureAfter(before, List.of(createdVpk));

        ToolMetadataBackupService.MetadataRestoreOutcome outcome = service.restore(before, after);

        assertEquals(0, outcome.getFailed());
        verify(tagStore).save("a.vpk", "old-primary", List.of("old-sub"));
        verify(tagStore).setHidden("a.vpk", true);
        verify(metaRepo).restoreMeta(any(ModMetaCache.class));
        verify(identityRepo).deleteByFilePath(vpk.toString());
        verify(identityRepo).upsert(any(ModIdentity.class));
        verify(recycleRepo).upsert(any(RecycleItemSummary.class));
        verify(recycleRepo).delete("r-new");
        verify(snapshotRepo).delete("snap-new");
        verify(identityRepo, times(1)).deleteByFilePath(createdVpk.toString());
    }

    @Test
    void irreversibleToolIsMarkedUnsupportedAndReportedAsWarning() {
        Path addons = tempDir.resolve("addons");
        when(registry.isIrreversibleUnsupported("purgeRecycleItems")).thenReturn(true);

        fileService.recordUnsupportedEffect(SESSION, "t1", "purgeRecycleItems", "{}");

        assertEquals(1, repository.records.size());
        AiChatToolBackupRecord record = repository.records.get(0);
        assertEquals(ToolBackupEffectKind.UNSUPPORTED, record.getEffectKind());
        assertEquals(ToolBackupStatus.UNSUPPORTED, record.getStatus());

        AiChatFileRestoreResult result = fileService.restoreForRemovedTurns(SESSION, List.of("t1"));

        assertEquals(1, result.getUnsupportedCount());
        assertEquals(1, result.getWarnings().size());
        assertTrue(result.getWarnings().get(0).contains("purgeRecycleItems"));
        assertEquals(0, result.getRestoredCount());
        assertEquals(0, result.getDeletedCount());
        assertEquals(ToolBackupStatus.UNSUPPORTED, repository.records.get(0).getStatus());
    }

    private static void write(Path path, String content) throws IOException {
        Files.writeString(path, content, StandardCharsets.UTF_8);
    }

    /** 内存仓储实现：模拟 ai_chat_tool_backup 表读写 */
    private static class StubBackupRepository implements IAiChatToolBackupRepository {

        private final List<AiChatToolBackupRecord> records = new ArrayList<>();
        private final Map<String, Integer> orderCounter = new HashMap<>();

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
            return orderCounter.merge(turnId, 1, Integer::sum);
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