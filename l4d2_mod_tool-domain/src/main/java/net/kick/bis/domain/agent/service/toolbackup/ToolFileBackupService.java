package net.kick.bis.domain.agent.service.toolbackup;

/*
 * 文件职责：工具副作用写前备份与轮次回滚核心服务（文件快照 + 元数据补偿 + 不可逆工具标记）。
 * 所属领域：agent。
 * 关键依赖：IAiChatToolBackupRepository、ToolFileEffectRegistry、ToolMetadataBackupService、DataDirs。
 * 被谁调用：FileBackupToolCallback（写前 prepare / 写后 complete / 不可逆工具 recordUnsupportedEffect）、
 *          ChatService（回滚 restoreForRemovedTurns、删除会话 cleanupSessionBackups）。
 * 数据来源/去向：目标文件 → <dataRoot>/backups/agent/<sessionId>/<turnId>/<uuid>_<name>；
 *               记录 → ai_chat_tool_backup 表；恢复时原子替换回目标位置并补偿 SQLite 索引。
 *
 * 语义：
 *   1. 简单文件写工具：对每个声明目标做写前快照；
 *   2. 复杂工具（移动/改名/回收站/快照恢复）：文件候选快照 + 目录前后差异扫描（发现新建文件）
 *      + SQLite 索引元数据快照（ToolMetadataBackupService）；
 *   3. 同轮次同路径只保留第一份写前快照，回滚多个轮次时取最早一轮写前快照；
 *   4. 写后状态包含 after_existed（路径可能存在/不存在），回滚时据此校验并恢复/删除；
 *   5. 不可逆清理工具仅登记 unsupported 记录，回滚时输出明确 warning，不假装可恢复。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.adapter.repository.IAiChatToolBackupRepository;
import net.kick.bis.domain.agent.model.valobj.AiChatFileRestoreResult;
import net.kick.bis.domain.agent.model.valobj.AiChatToolBackupRecord;
import net.kick.bis.types.common.DataDirs;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

/**
 * 工具副作用写前备份与恢复服务。
 */
@Slf4j
@Service
public class ToolFileBackupService {

    private static final int ERROR_MESSAGE_MAX_LENGTH = 500;
    private static final int BUFFER_SIZE = 8192;
    private static final int WATCH_FILE_LIMIT = 20000;

    @Autowired
    private IAiChatToolBackupRepository aiChatToolBackupRepository;

    @Autowired
    private ToolFileEffectRegistry toolFileEffectRegistry;

    @Autowired
    private ToolMetadataBackupService toolMetadataBackupService;

    /** 测试可注入的备份根目录；生产环境为 null 时使用 DataDirs.backups()/agent */
    private Path backupBaseDir;

    /**
     * 工具执行前准备写前快照（文件快照 + 复杂工具元数据快照）。
     *
     * @param sessionId 会话 ID
     * @param turnId    轮次 ID
     * @param toolName  工具名
     * @param toolInput 工具入参 JSON
     * @return 备份句柄；工具不在白名单或没有需要备份的目标时返回 noop 句柄
     * @throws RuntimeException 目标解析或快照失败（调用方按 fail-closed 拒绝执行工具）
     */
    public synchronized ToolCallBackup prepare(String sessionId, String turnId, String toolName, String toolInput) {
        if (!toolFileEffectRegistry.supports(toolName)) {
            return ToolCallBackup.noop();
        }
        boolean metadataTool = toolFileEffectRegistry.requiresMetadataSnapshot(toolName);
        List<Path> targets = toolFileEffectRegistry.resolve(toolName, toolInput);
        if (targets == null) {
            targets = List.of();
        }
        if (!metadataTool && targets.isEmpty()) {
            return ToolCallBackup.noop();
        }

        List<AiChatToolBackupRecord> records = new ArrayList<>(targets.size() + 1);
        boolean createdAnyRecord = false;
        for (Path rawTarget : targets) {
            if (rawTarget == null) {
                continue;
            }
            Path target = rawTarget.toAbsolutePath().normalize();
            if (Files.exists(target) && !Files.isRegularFile(target)) {
                throw new IllegalStateException("目标路径不是普通文件，暂不支持文件级备份：" + target);
            }
            // 同轮同路径已备份过：复用第一份写前快照，避免重复占用磁盘；同时保留唯一约束
            AiChatToolBackupRecord existing = aiChatToolBackupRepository.findByTurnIdAndTargetPath(turnId, target.toString());
            if (existing != null) {
                records.add(existing);
                createdAnyRecord = true;
                continue;
            }

            boolean existedBefore = Files.isRegularFile(target);
            String backupRelPath = null;
            String beforeSha256 = null;
            Long fileSize = null;
            if (existedBefore) {
                try {
                    fileSize = Files.size(target);
                    String safeSession = safePathSegment(sessionId);
                    String safeTurn = safePathSegment(turnId);
                    String safeFileName = safePathSegment(target.getFileName() == null ? "file" : target.getFileName().toString());
                    backupRelPath = safeSession + "/" + safeTurn + "/" + UUID.randomUUID() + "_" + safeFileName;
                    Path backupFile = resolveBackupFile(backupRelPath);
                    if (backupFile == null) {
                        throw new IllegalStateException("备份路径非法：" + backupRelPath);
                    }
                    Files.createDirectories(backupFile.getParent());
                    Files.copy(target, backupFile, StandardCopyOption.REPLACE_EXISTING);
                    beforeSha256 = sha256(backupFile);
                } catch (IOException e) {
                    throw new IllegalStateException("写入前备份失败：" + e.getMessage(), e);
                }
            }

            AiChatToolBackupRecord record = AiChatToolBackupRecord.builder()
                    .id(UUID.randomUUID().toString())
                    .sessionId(sessionId)
                    .turnId(turnId)
                    .toolName(toolName)
                    .toolCallOrder(aiChatToolBackupRepository.nextToolCallOrder(turnId))
                    .targetPath(target.toString())
                    .backupRelPath(backupRelPath)
                    .existedBefore(existedBefore)
                    .fileSize(fileSize)
                    .beforeSha256(beforeSha256)
                    .effectKind(ToolBackupEffectKind.FILE)
                    .status(ToolBackupStatus.PENDING)
                    .build();
            aiChatToolBackupRepository.create(record);
            records.add(record);
            createdAnyRecord = true;
            log.info("[ToolBackup] 写前文件快照完成 sessionId={} turnId={} tool={} target={} existed={} size={} backup={}",
                    sessionId, turnId, toolName, target, existedBefore, fileSize, backupRelPath);
        }

        if (metadataTool) {
            // 复杂工具即使没有候选文件（例如目标已在写前被移走）也要记录元数据快照
            String metadataBeforeJson = toolMetadataBackupService.capture(toolName, toolInput, targets);
            String syntheticPath = "__meta__/" + toolName + "/" + UUID.randomUUID();
            AiChatToolBackupRecord metaRecord = AiChatToolBackupRecord.builder()
                    .id(UUID.randomUUID().toString())
                    .sessionId(sessionId)
                    .turnId(turnId)
                    .toolName(toolName)
                    .toolCallOrder(aiChatToolBackupRepository.nextToolCallOrder(turnId))
                    .targetPath(syntheticPath)
                    .existedBefore(true)
                    .effectKind(ToolBackupEffectKind.METADATA)
                    .metadataBeforeJson(metadataBeforeJson)
                    .status(ToolBackupStatus.PENDING)
                    .build();
            aiChatToolBackupRepository.create(metaRecord);
            records.add(metaRecord);
            createdAnyRecord = true;
        }

        if (!createdAnyRecord) {
            return ToolCallBackup.noop();
        }

        // 复杂工具：记录执行前监听目录中的文件清单，complete 时做差异扫描发现动态新建文件
        List<Path> watchDirs = List.of();
        // 复杂工具：记录执行前监听目录中的文件清单，complete 时做差异扫描发现动态新建文件
        Map<String, String> watchBefore = new LinkedHashMap<>();
        if (metadataTool) {
            try {
                watchDirs = toolFileEffectRegistry.watchDirectories(toolName, toolInput);
                watchBefore = scanWatchedFiles(watchDirs);
            } catch (Exception e) {
                log.warn("[ToolBackup] 记录监听目录写前文件清单失败 tool={} error={}", toolName, e.getMessage());
            }
        }
        return new ToolCallBackup(records, turnId, toolName, watchDirs, watchBefore);
    }

    /**
     * 工具执行结束后回填修改后的文件状态，并对复杂工具做目录差异扫描与元数据写后补充。
     *
     * @param handle 写前准备的句柄（noop 时直接返回）
     * @param error  工具抛出的异常；正常返回时为 null
     */
    public void complete(ToolCallBackup handle, Throwable error) {
        if (handle == null || handle.isNoop()) {
            return;
        }
        if (!handle.markCompleted()) {
            return;
        }
        String errorMessage = error == null ? null : truncate(error.getClass().getSimpleName()
                + (error.getMessage() == null ? "" : ": " + error.getMessage()), ERROR_MESSAGE_MAX_LENGTH);
        String turnId = handle.getTurnId();

        // 1）目录差异扫描：找出工具执行后新出现的文件（回收站条目文件、改名后的新目标、快照恢复新建文件等）
        List<Path> addedPaths = new ArrayList<>();
        if (!handle.getWatchDirs().isEmpty()) {
            try {
                // 使用 prepare 阶段捕获的监听目录，避免执行后重新解析（此时回收站条目/快照状态可能已变化）
                Map<String, String> after = scanWatchedFiles(handle.getWatchDirs());
                Set<String> knownPaths = new LinkedHashSet<>();
                for (AiChatToolBackupRecord record : handle.getRecords()) {
                    if (record.getTargetPath() != null && !record.getTargetPath().startsWith("__")) {
                        knownPaths.add(watchKey(Paths.get(record.getTargetPath())));
                    }
                }
                for (Map.Entry<String, String> entry : after.entrySet()) {
                    if (!handle.getWatchBeforeFiles().containsKey(entry.getKey()) && !knownPaths.contains(entry.getKey())) {
                        addedPaths.add(Paths.get(entry.getValue()));
                    }
                }
            } catch (Exception e) {
                log.warn("[ToolBackup] 执行后目录差异扫描失败 tool={} error={}", handle.getToolName(), e.getMessage());
            }
        }

        // 2）新出现的文件补建 existedBefore=false 的记录（回滚时删除）
        for (Path added : addedPaths) {
            try {
                Path target = added.toAbsolutePath().normalize();
                String targetPath = target.toString();
                AiChatToolBackupRecord existing = aiChatToolBackupRepository.findByTurnIdAndTargetPath(turnId, targetPath);
                boolean exists = Files.isRegularFile(target);
                String afterSha = exists ? sha256(target) : null;
                Long afterSize = exists ? Files.size(target) : null;
                String status = error == null ? ToolBackupStatus.APPLIED : ToolBackupStatus.PARTIAL;
                if (existing != null) {
                    aiChatToolBackupRepository.updateAfter(existing.getId(), afterSha, afterSize, exists, status, errorMessage);
                    continue;
                }
                AiChatToolBackupRecord record = AiChatToolBackupRecord.builder()
                        .id(UUID.randomUUID().toString())
                        .sessionId(handle.getRecords().isEmpty() ? null : handle.getRecords().get(0).getSessionId())
                        .turnId(turnId)
                        .toolName(handle.getToolName())
                        .toolCallOrder(aiChatToolBackupRepository.nextToolCallOrder(turnId))
                        .targetPath(targetPath)
                        .existedBefore(false)
                        .afterSha256(afterSha)
                        .afterSize(afterSize)
                        .afterExisted(exists)
                        .effectKind(ToolBackupEffectKind.FILE)
                        .status(status)
                        .errorMessage(errorMessage)
                        .build();
                aiChatToolBackupRepository.create(record);
                log.info("[ToolBackup] 记录动态新建文件 sessionId={} turnId={} tool={} path={} status={}",
                        record.getSessionId(), turnId, handle.getToolName(), targetPath, status);
            } catch (Exception e) {
                log.error("[ToolBackup] 记录动态新建文件失败 path={}", added, e);
            }
        }

        // 3）回填已有记录（文件记录 + 元数据记录）
        for (AiChatToolBackupRecord record : handle.getRecords()) {
            try {
                if (ToolBackupEffectKind.METADATA.equals(record.getEffectKind())) {
                    String afterJson;
                    try {
                        afterJson = toolMetadataBackupService.captureAfter(record.getMetadataBeforeJson(), addedPaths);
                    } catch (Exception e) {
                        log.error("[ToolBackup] 元数据写后捕获失败 id={}", record.getId(), e);
                        aiChatToolBackupRepository.updateMetadataAfter(record.getId(), null, ToolBackupStatus.FAILED,
                                truncate("元数据写后捕获失败：" + e.getMessage(), ERROR_MESSAGE_MAX_LENGTH));
                        continue;
                    }
                    String status = error == null ? ToolBackupStatus.APPLIED : ToolBackupStatus.PARTIAL;
                    aiChatToolBackupRepository.updateMetadataAfter(record.getId(), afterJson, status, errorMessage);
                    continue;
                }
                Path target = Paths.get(record.getTargetPath());
                boolean exists = Files.isRegularFile(target);
                String afterSha256 = exists ? sha256(target) : null;
                Long afterSize = exists ? Files.size(target) : null;
                String status;
                if (error == null) {
                    status = ToolBackupStatus.APPLIED;
                } else if (java.util.Objects.equals(record.getExistedBefore(), exists)
                        && java.util.Objects.equals(record.getBeforeSha256(), afterSha256)) {
                    status = ToolBackupStatus.FAILED;
                } else {
                    status = ToolBackupStatus.PARTIAL;
                }
                aiChatToolBackupRepository.updateAfter(record.getId(), afterSha256, afterSize, exists, status, errorMessage);
            } catch (Exception e) {
                // 回填失败不掩盖工具本身的结果/异常，但必须留日志便于排查
                log.error("[ToolBackup] 回填工具执行后状态失败 id={} target={}", record.getId(), record.getTargetPath(), e);
            }
        }
    }

    /**
     * 是否为不可逆清理工具（不做备份、不阻断执行，仅在成功后登记 warning）。
     */
    public boolean isIrreversibleUnsupported(String toolName) {
        return toolFileEffectRegistry.isIrreversibleUnsupported(toolName);
    }

    /**
     * 登记不可逆清理工具的执行记录：不做文件/元数据备份，回滚时输出明确 warning，不假装可恢复。
     */
    public synchronized void recordUnsupportedEffect(String sessionId, String turnId, String toolName, String toolInput) {
        if (sessionId == null || sessionId.isBlank() || turnId == null || turnId.isBlank()) {
            return;
        }
        if (!toolFileEffectRegistry.isIrreversibleUnsupported(toolName)) {
            return;
        }
        String syntheticPath = "__unsupported__/" + toolName + "/" + UUID.randomUUID();
        AiChatToolBackupRecord record = AiChatToolBackupRecord.builder()
                .id(UUID.randomUUID().toString())
                .sessionId(sessionId)
                .turnId(turnId)
                .toolName(toolName)
                .toolCallOrder(aiChatToolBackupRepository.nextToolCallOrder(turnId))
                .targetPath(syntheticPath)
                .existedBefore(true)
                .effectKind(ToolBackupEffectKind.UNSUPPORTED)
                .status(ToolBackupStatus.UNSUPPORTED)
                .errorMessage("不可逆清理操作，无法自动恢复")
                .build();
        aiChatToolBackupRepository.create(record);
        log.warn("[ToolBackup] 不可逆清理工具已登记 unsupported sessionId={} turnId={} tool={}", sessionId, turnId, toolName);
    }

    /**
     * 会话回滚时恢复被删除轮次造成的文件副作用与数据库索引副作用。
     *
     * @param sessionId      会话 ID
     * @param removedTurnIds 被删除的轮次 ID（按轮次时间升序；同一文件多轮出现时取最早一轮的写前快照）
     * @return 恢复结果摘要（文件成功/删除/跳过/失败 + 元数据补偿 + 不可逆告警）
     */
    public AiChatFileRestoreResult restoreForRemovedTurns(String sessionId, List<String> removedTurnIds) {
        AiChatFileRestoreResult.AiChatFileRestoreResultBuilder summary = AiChatFileRestoreResult.builder();
        List<AiChatFileRestoreResult.Conflict> conflicts = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        if (removedTurnIds == null || removedTurnIds.isEmpty()) {
            return summary.conflicts(conflicts).warnings(warnings).build();
        }
        List<AiChatToolBackupRecord> records = aiChatToolBackupRepository.listByTurnIds(removedTurnIds);
        if (records == null || records.isEmpty()) {
            return summary.conflicts(conflicts).warnings(warnings).build();
        }

        // 轮次顺序以调用方传入的 removedTurnIds 为准（DB 中同毫秒插入时 create_time 可能相同）
        Map<String, Integer> turnOrder = new HashMap<>();
        for (int i = 0; i < removedTurnIds.size(); i++) {
            turnOrder.put(removedTurnIds.get(i), i);
        }

        // 按效果类型分桶
        Map<String, List<AiChatToolBackupRecord>> fileGroups = new LinkedHashMap<>();
        Map<String, List<AiChatToolBackupRecord>> metaGroups = new LinkedHashMap<>();
        List<AiChatToolBackupRecord> unsupportedRecords = new ArrayList<>();
        for (AiChatToolBackupRecord record : records) {
            if (record == null || record.getTargetPath() == null) {
                continue;
            }
            if (sessionId != null && record.getSessionId() != null && !sessionId.equals(record.getSessionId())) {
                continue;
            }
            String kind = record.getEffectKind() == null ? ToolBackupEffectKind.FILE : record.getEffectKind();
            if (ToolBackupEffectKind.UNSUPPORTED.equals(kind)) {
                unsupportedRecords.add(record);
            } else if (ToolBackupEffectKind.METADATA.equals(kind)) {
                metaGroups.computeIfAbsent(record.getTargetPath(), key -> new ArrayList<>()).add(record);
            } else {
                fileGroups.computeIfAbsent(record.getTargetPath(), key -> new ArrayList<>()).add(record);
            }
        }

        // ========== 1）文件恢复 ==========
        int restored = 0;
        int deleted = 0;
        int skipped = 0;
        int failed = 0;
        List<String> targetPaths = new ArrayList<>(fileGroups.keySet());
        targetPaths.sort(Comparator.naturalOrder());
        for (String targetPath : targetPaths) {
            List<AiChatToolBackupRecord> group = fileGroups.get(targetPath);
            AiChatToolBackupRecord earliest = null;
            AiChatToolBackupRecord latest = null;
            for (AiChatToolBackupRecord record : group) {
                if (earliest == null || compareRecordOrder(record, earliest, turnOrder) < 0) {
                    earliest = record;
                }
                if (latest == null || compareRecordOrder(record, latest, turnOrder) > 0) {
                    latest = record;
                }
            }
            LocalDateTime now = LocalDateTime.now();
            try {
                // 恢复内容取最早一轮写前快照；冲突校验取最后一轮执行后的状态（含 afterExisted）
                RestoreOutcome outcome = restoreSingle(earliest, latest);
                String status = switch (outcome.type) {
                    case RESTORED, DELETED, NOOP -> ToolBackupStatus.RESTORED;
                    case SKIPPED_CONFLICT -> ToolBackupStatus.SKIPPED_CONFLICT;
                    case FAILED -> ToolBackupStatus.FAILED;
                };
                if (outcome.type == RestoreOutcomeType.RESTORED) {
                    restored++;
                } else if (outcome.type == RestoreOutcomeType.DELETED) {
                    deleted++;
                } else if (outcome.type == RestoreOutcomeType.SKIPPED_CONFLICT) {
                    skipped++;
                    conflicts.add(new AiChatFileRestoreResult.Conflict(targetPath, outcome.reason));
                } else if (outcome.type == RestoreOutcomeType.FAILED) {
                    failed++;
                    conflicts.add(new AiChatFileRestoreResult.Conflict(targetPath, outcome.reason));
                }
                for (AiChatToolBackupRecord record : group) {
                    aiChatToolBackupRepository.updateRestore(record.getId(), status,
                            outcome.type == RestoreOutcomeType.RESTORED || outcome.type == RestoreOutcomeType.DELETED
                                    || outcome.type == RestoreOutcomeType.NOOP ? null : truncate(outcome.reason, ERROR_MESSAGE_MAX_LENGTH), now);
                }
            } catch (Exception e) {
                failed++;
                String reason = "恢复文件失败：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                conflicts.add(new AiChatFileRestoreResult.Conflict(targetPath, reason));
                for (AiChatToolBackupRecord record : group) {
                    try {
                        aiChatToolBackupRepository.updateRestore(record.getId(), ToolBackupStatus.FAILED, truncate(reason, ERROR_MESSAGE_MAX_LENGTH), now);
                    } catch (Exception updateError) {
                        log.error("[ToolBackup] 回填恢复失败状态出错 id={}", record.getId(), updateError);
                    }
                }
                log.error("[ToolBackup] 恢复文件失败 target={}", targetPath, e);
            }
        }

        // ========== 2）元数据补偿（文件恢复之后执行，索引指向恢复后的文件状态）==========
        int metadataRestored = 0;
        int metadataFailed = 0;
        for (Map.Entry<String, List<AiChatToolBackupRecord>> entry : metaGroups.entrySet()) {
            String syntheticPath = entry.getKey();
            List<AiChatToolBackupRecord> group = entry.getValue();
            AiChatToolBackupRecord earliest = null;
            AiChatToolBackupRecord latest = null;
            for (AiChatToolBackupRecord record : group) {
                if (earliest == null || compareRecordOrder(record, earliest, turnOrder) < 0) {
                    earliest = record;
                }
                if (latest == null || compareRecordOrder(record, latest, turnOrder) > 0) {
                    latest = record;
                }
            }
            LocalDateTime now = LocalDateTime.now();
            try {
                ToolMetadataBackupService.MetadataRestoreOutcome outcome =
                        toolMetadataBackupService.restore(earliest.getMetadataBeforeJson(), latest.getMetadataAfterJson());
                metadataRestored += outcome.getRestored();
                metadataFailed += outcome.getFailed();
                String error = outcome.getErrors().isEmpty() ? null : truncate(String.join("；", outcome.getErrors()), ERROR_MESSAGE_MAX_LENGTH);
                if (outcome.getFailed() > 0 && error != null) {
                    conflicts.add(new AiChatFileRestoreResult.Conflict("数据库索引", error));
                }
                String status = outcome.getFailed() == 0 ? ToolBackupStatus.RESTORED : ToolBackupStatus.FAILED;
                for (AiChatToolBackupRecord record : group) {
                    aiChatToolBackupRepository.updateRestore(record.getId(), status, error, now);
                }
            } catch (Exception e) {
                metadataFailed++;
                String reason = "恢复数据库索引失败：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                conflicts.add(new AiChatFileRestoreResult.Conflict("数据库索引", reason));
                for (AiChatToolBackupRecord record : group) {
                    try {
                        aiChatToolBackupRepository.updateRestore(record.getId(), ToolBackupStatus.FAILED,
                                truncate(reason, ERROR_MESSAGE_MAX_LENGTH), now);
                    } catch (Exception updateError) {
                        log.error("[ToolBackup] 回填元数据恢复状态出错 id={}", record.getId(), updateError);
                    }
                }
                log.error("[ToolBackup] 恢复元数据失败 path={}", syntheticPath, e);
            }
        }

        // ========== 3）不可逆工具告警（不做假恢复）==========
        int unsupportedCount = 0;
        LocalDateTime now = LocalDateTime.now();
        for (AiChatToolBackupRecord record : unsupportedRecords) {
            unsupportedCount++;
            warnings.add("工具 " + record.getToolName() + " 属于不可逆清理操作，已执行但无法自动恢复");
            try {
                aiChatToolBackupRepository.updateRestore(record.getId(), ToolBackupStatus.UNSUPPORTED,
                        record.getErrorMessage(), now);
            } catch (Exception e) {
                log.warn("[ToolBackup] 回填不可逆记录状态失败 id={} error={}", record.getId(), e.getMessage());
            }
        }

        log.info("[ToolBackup] 回滚恢复完成 sessionId={} turns={} restored={} deleted={} skipped={} failed={} metaRestored={} metaFailed={} unsupported={}",
                sessionId, removedTurnIds.size(), restored, deleted, skipped, failed, metadataRestored, metadataFailed, unsupportedCount);
        return summary.restoredCount(restored).deletedCount(deleted).skippedCount(skipped)
                .failedCount(failed).metadataRestoredCount(metadataRestored).metadataFailedCount(metadataFailed)
                .unsupportedCount(unsupportedCount).warnings(warnings).conflicts(conflicts).build();
    }

    /**
     * 删除会话时清理其备份文件目录（逻辑删除的会话不再可回滚，释放磁盘空间）。
     *
     * @param sessionId 会话 ID
     */
    public void cleanupSessionBackups(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        Path dir = resolveBackupBaseDir().resolve(safePathSegment(sessionId));
        if (!Files.exists(dir)) {
            return;
        }
        try {
            try (var stream = Files.walk(dir)) {
                stream.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException e) {
                        log.warn("[ToolBackup] 清理会话备份文件失败 path={} error={}", path, e.getMessage());
                    }
                });
            }
        } catch (IOException e) {
            log.warn("[ToolBackup] 清理会话备份目录失败 sessionId={} error={}", sessionId, e.getMessage());
        }
    }

    /**
     * 恢复单个路径；仅做文件系统操作，不更新数据库。
     *
     * <p>写后状态由 latest.afterExisted 给出（旧数据为 null 时按 afterSha 推断）：
     * 存在且哈希匹配 → 可覆盖/删除；不存在 → 只接受目标当前也不存在（移走后恢复快照）。
     */
    private RestoreOutcome restoreSingle(AiChatToolBackupRecord earliest, AiChatToolBackupRecord latest) {
        AiChatToolBackupRecord record = earliest;
        Path target;
        try {
            target = Paths.get(record.getTargetPath()).toAbsolutePath().normalize();
        } catch (Exception e) {
            return RestoreOutcome.skipped("目标路径非法：" + record.getTargetPath());
        }
        boolean targetExists = Files.exists(target);
        boolean targetRegularFile = targetExists && Files.isRegularFile(target);
        String currentHash = null;
        if (targetRegularFile) {
            try {
                currentHash = sha256(target);
            } catch (IOException e) {
                return RestoreOutcome.failed("读取目标文件失败：" + e.getMessage());
            }
        }
        boolean beforeExisted = Boolean.TRUE.equals(record.getExistedBefore());
        boolean expectedAfterExisted = expectedAfterExisted(latest, beforeExisted);

        if (beforeExisted) {
            Path backupFile = record.getBackupRelPath() == null ? null : resolveBackupFile(record.getBackupRelPath());
            if (backupFile == null || !Files.isRegularFile(backupFile)) {
                return RestoreOutcome.skipped("写前快照文件不存在，无法恢复");
            }
            // 当前内容已经等于写前内容：无需重复覆盖（幂等）
            if (targetRegularFile && currentHash != null && currentHash.equals(record.getBeforeSha256())) {
                return RestoreOutcome.restored();
            }
            if (!expectedAfterExisted) {
                // 工具把该路径移走/删除了：写后应为不存在，当前不存在时直接把写前快照放回
                if (!targetExists) {
                    try {
                        restoreFileAtomically(backupFile, target);
                        return RestoreOutcome.restored();
                    } catch (IOException e) {
                        return RestoreOutcome.failed("恢复被移走的文件失败：" + e.getMessage());
                    }
                }
                return RestoreOutcome.skipped("目标路径在 AI 移走后已被重新创建或改为目录，跳过覆盖");
            }
            String expectedAfter = latest.getAfterSha256();
            if (expectedAfter == null || expectedAfter.isBlank()) {
                return RestoreOutcome.skipped("缺少工具执行后的文件校验值，无法确认文件未被再次修改");
            }
            if (!targetRegularFile) {
                return RestoreOutcome.skipped("目标文件当前不存在或不是普通文件，与记录不一致");
            }
            if (currentHash == null || !currentHash.equals(expectedAfter)) {
                return RestoreOutcome.skipped("文件在 AI 修改后已被再次改动，跳过覆盖");
            }
            try {
                restoreFileAtomically(backupFile, target);
                return RestoreOutcome.restored();
            } catch (IOException e) {
                return RestoreOutcome.failed("恢复文件失败：" + e.getMessage());
            }
        }

        // 写前不存在：回滚目标是删除 AI 新增的文件 / 或在写后本不存在时无操作
        if (!expectedAfterExisted) {
            if (!targetExists) {
                return RestoreOutcome.noop();
            }
            return RestoreOutcome.skipped("目标路径写后本应不存在，但当前存在，跳过删除");
        }
        if (!targetExists) {
            return RestoreOutcome.noop();
        }
        if (!targetRegularFile) {
            return RestoreOutcome.skipped("目标路径已不是普通文件，跳过删除");
        }
        String expectedAfter = latest.getAfterSha256();
        if (expectedAfter == null || expectedAfter.isBlank()) {
            return RestoreOutcome.skipped("缺少工具执行后的文件校验值，无法确认新建文件未被再次修改");
        }
        if (currentHash == null || !currentHash.equals(expectedAfter)) {
            return RestoreOutcome.skipped("新建文件在 AI 修改后已被再次改动，跳过删除");
        }
        try {
            Files.delete(target);
            return RestoreOutcome.deleted();
        } catch (IOException e) {
            return RestoreOutcome.failed("删除新建文件失败：" + e.getMessage());
        }
    }

    /** 推断写后该路径是否存在；旧数据 afterExisted 为 null 时按 afterSha 是否为空兼容推断 */
    private static boolean expectedAfterExisted(AiChatToolBackupRecord latest, boolean beforeExisted) {
        if (latest.getAfterExisted() != null) {
            return latest.getAfterExisted();
        }
        String afterSha = latest.getAfterSha256();
        if (afterSha != null && !afterSha.isBlank()) {
            return true;
        }
        // 旧记录：写前存在但写后无哈希，说明工具执行后文件被删除/移走；写前不存在且写后无哈希，视为未创建
        return false;
    }

    /** 同目录临时文件 + ATOMIC_MOVE 恢复（不支持原子移动的文件系统降级为 REPLACE_EXISTING） */
    private static void restoreFileAtomically(Path backupFile, Path target) throws IOException {
        Path parent = target.getParent();
        if (parent == null) {
            throw new IOException("目标文件没有父目录：" + target);
        }
        Files.createDirectories(parent);
        Path temp = Files.createTempFile(parent, ".ai-restore-", ".tmp");
        try {
            Files.copy(backupFile, temp, StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** 轮次顺序优先按调用方传入顺序，同轮次内再按工具调用顺序；保证最早/最后记录判定稳定 */
    private int compareRecordOrder(AiChatToolBackupRecord left, AiChatToolBackupRecord right, Map<String, Integer> turnOrder) {
        int byTurn = Integer.compare(turnIndex(left, turnOrder), turnIndex(right, turnOrder));
        if (byTurn != 0) {
            return byTurn;
        }
        int leftOrder = left.getToolCallOrder() == null ? Integer.MAX_VALUE : left.getToolCallOrder();
        int rightOrder = right.getToolCallOrder() == null ? Integer.MAX_VALUE : right.getToolCallOrder();
        return Integer.compare(leftOrder, rightOrder);
    }

    private int turnIndex(AiChatToolBackupRecord record, Map<String, Integer> turnOrder) {
        Integer index = record.getTurnId() == null ? null : turnOrder.get(record.getTurnId());
        return index == null ? Integer.MAX_VALUE : index;
    }

    // ==================== 监听目录扫描 ====================

    private Map<String, String> scanWatchedFiles(List<Path> dirs) {
        Map<String, String> result = new LinkedHashMap<>();
        if (dirs == null || dirs.isEmpty()) {
            return result;
        }
        Set<Path> uniqueDirs = new LinkedHashSet<>();
        for (Path dir : dirs) {
            if (dir != null) {
                uniqueDirs.add(dir.toAbsolutePath().normalize());
            }
        }
        int count = 0;
        for (Path dir : uniqueDirs) {
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> stream = Files.walk(dir)) {
                List<Path> files = stream.filter(Files::isRegularFile).toList();
                for (Path file : files) {
                    if (count++ >= WATCH_FILE_LIMIT) {
                        log.warn("[ToolBackup] 监听目录文件数超过上限 {}，停止扫描 dir={}", WATCH_FILE_LIMIT, dir);
                        return result;
                    }
                    String key = watchKey(file);
                    if (!result.containsKey(key)) {
                        result.put(key, file.toAbsolutePath().normalize().toString());
                    }
                }
            } catch (Exception e) {
                log.warn("[ToolBackup] 扫描监听目录失败 dir={} error={}", dir, e.getMessage());
            }
        }
        return result;
    }

    private static String watchKey(Path file) {
        return file.toAbsolutePath().normalize().toString().replace('\\', '/').toLowerCase(Locale.ROOT);
    }

    private Path resolveBackupBaseDir() {
        Path base = backupBaseDir != null ? backupBaseDir : DataDirs.backups().resolve("agent");
        return base.toAbsolutePath().normalize();
    }

    private Path resolveBackupFile(String relPath) {
        if (relPath == null || relPath.isBlank()) {
            return null;
        }
        Path base = resolveBackupBaseDir();
        Path resolved = base.resolve(relPath).normalize();
        // 防止相对路径逃逸出备份根目录
        if (!resolved.startsWith(base)) {
            return null;
        }
        return resolved;
    }

    private static String safePathSegment(String value) {
        if (value == null || value.isBlank()) {
            return "_";
        }
        return value.replaceAll("[\\\\/:*?\"<>|\\s]+", "_");
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    /** 流式计算文件 SHA-256（十六进制小写） */
    static String sha256(Path file) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (Exception e) {
            throw new IllegalStateException("当前 JVM 不支持 SHA-256", e);
        }
        byte[] buffer = new byte[BUFFER_SIZE];
        try (InputStream in = Files.newInputStream(file)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    /** 写前备份句柄：携带本次工具调用涉及的所有备份记录、监听目录写前文件清单 */
    public static final class ToolCallBackup {
        private final List<AiChatToolBackupRecord> records;
        private final boolean noop;
        private final String turnId;
        private final String toolName;
        private final List<Path> watchDirs;
        private final Map<String, String> watchBeforeFiles;
        private final AtomicBoolean completed = new AtomicBoolean(false);

        private ToolCallBackup(List<AiChatToolBackupRecord> records, String turnId, String toolName,
                               List<Path> watchDirs, Map<String, String> watchBeforeFiles) {
            this.records = records;
            this.noop = false;
            this.turnId = turnId;
            this.toolName = toolName;
            this.watchDirs = watchDirs == null ? List.of() : watchDirs;
            this.watchBeforeFiles = watchBeforeFiles == null ? Map.of() : watchBeforeFiles;
        }

        private ToolCallBackup() {
            this.records = List.of();
            this.noop = true;
            this.turnId = null;
            this.toolName = null;
            this.watchDirs = List.of();
            this.watchBeforeFiles = Map.of();
        }

        public static ToolCallBackup noop() {
            return new ToolCallBackup();
        }

        public boolean isNoop() {
            return noop;
        }

        public List<AiChatToolBackupRecord> getRecords() {
            return records;
        }

        public String getTurnId() {
            return turnId;
        }

        public String getToolName() {
            return toolName;
        }

        public List<Path> getWatchDirs() {
            return watchDirs;
        }

        public Map<String, String> getWatchBeforeFiles() {
            return watchBeforeFiles;
        }

        boolean markCompleted() {
            return completed.compareAndSet(false, true);
        }
    }

    private enum RestoreOutcomeType {
        RESTORED, DELETED, SKIPPED_CONFLICT, FAILED, NOOP
    }

    private static final class RestoreOutcome {
        private final RestoreOutcomeType type;
        private final String reason;

        private RestoreOutcome(RestoreOutcomeType type, String reason) {
            this.type = type;
            this.reason = reason;
        }

        static RestoreOutcome restored() {
            return new RestoreOutcome(RestoreOutcomeType.RESTORED, null);
        }

        static RestoreOutcome deleted() {
            return new RestoreOutcome(RestoreOutcomeType.DELETED, null);
        }

        static RestoreOutcome skipped(String reason) {
            return new RestoreOutcome(RestoreOutcomeType.SKIPPED_CONFLICT, reason);
        }

        static RestoreOutcome failed(String reason) {
            return new RestoreOutcome(RestoreOutcomeType.FAILED, reason);
        }

        static RestoreOutcome noop() {
            return new RestoreOutcome(RestoreOutcomeType.NOOP, null);
        }
    }
}