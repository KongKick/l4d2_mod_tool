package net.kick.bis.infrastructure.adapter.repository;

/*
 * 文件职责：工具文件备份仓储的 SQLite 实现，负责 PO ↔ 领域记录转换。
 * 所属层：infrastructure / adapter.repository。
 * 关键依赖：AiChatToolBackupMapper、AiChatToolBackupPO。
 * 数据流：ToolFileBackupService → IAiChatToolBackupRepository → 本类 → ai_chat_tool_backup 表。
 */

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import net.kick.bis.domain.agent.adapter.repository.IAiChatToolBackupRepository;
import net.kick.bis.domain.agent.model.valobj.AiChatToolBackupRecord;
import net.kick.bis.infrastructure.dao.mapper.AiChatToolBackupMapper;
import net.kick.bis.infrastructure.dao.po.AiChatToolBackupPO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 工具文件备份仓储的 SQLite 实现。
 */
@Component
public class AiChatToolBackupRepositoryImpl implements IAiChatToolBackupRepository {

    @Autowired
    private AiChatToolBackupMapper aiChatToolBackupMapper;

    @Override
    public void create(AiChatToolBackupRecord record) {
        if (record == null || record.getId() == null || record.getId().isBlank()) {
            throw new IllegalArgumentException("备份记录 ID 不能为空");
        }
        AiChatToolBackupPO po = AiChatToolBackupPO.builder()
                .id(record.getId())
                .sessionId(record.getSessionId())
                .turnId(record.getTurnId())
                .toolName(record.getToolName())
                .toolCallOrder(record.getToolCallOrder() == null ? 0 : record.getToolCallOrder())
                .targetPath(record.getTargetPath())
                .backupRelPath(record.getBackupRelPath())
                .existedBefore(Boolean.TRUE.equals(record.getExistedBefore()))
                .fileSize(record.getFileSize())
                .beforeSha256(record.getBeforeSha256())
                .afterSha256(record.getAfterSha256())
                .afterSize(record.getAfterSize())
                .afterExisted(record.getAfterExisted())
                .effectKind(record.getEffectKind() == null ? "file" : record.getEffectKind())
                .metadataBeforeJson(record.getMetadataBeforeJson())
                .metadataAfterJson(record.getMetadataAfterJson())
                .status(record.getStatus())
                .errorMessage(record.getErrorMessage())
                .restoreTime(record.getRestoreTime())
                .build();
        aiChatToolBackupMapper.insert(po);
    }

    @Override
    public AiChatToolBackupRecord findByTurnIdAndTargetPath(String turnId, String targetPath) {
        if (turnId == null || turnId.isBlank() || targetPath == null || targetPath.isBlank()) {
            return null;
        }
        AiChatToolBackupPO po = aiChatToolBackupMapper.selectByTurnAndPath(turnId, targetPath);
        return po == null ? null : toRecord(po);
    }

    @Override
    public int nextToolCallOrder(String turnId) {
        if (turnId == null || turnId.isBlank()) {
            return 1;
        }
        return aiChatToolBackupMapper.nextToolCallOrder(turnId);
    }

    @Override
    public void updateAfter(String id, String afterSha256, Long afterSize, Boolean afterExisted,
                            String status, String errorMessage) {
        if (id == null || id.isBlank()) {
            return;
        }
        aiChatToolBackupMapper.updateAfter(id, afterSha256, afterSize, afterExisted, status, errorMessage,
                LocalDateTime.now());
    }

    @Override
    public void updateMetadataAfter(String id, String metadataAfterJson, String status, String errorMessage) {
        if (id == null || id.isBlank()) {
            return;
        }
        aiChatToolBackupMapper.updateMetadataAfter(id, metadataAfterJson, status, errorMessage, LocalDateTime.now());
    }

    @Override
    public List<AiChatToolBackupRecord> listByTurnIds(List<String> turnIds) {
        if (turnIds == null || turnIds.isEmpty()) {
            return new ArrayList<>();
        }
        List<String> validIds = turnIds.stream().filter(id -> id != null && !id.isBlank()).distinct().toList();
        if (validIds.isEmpty()) {
            return new ArrayList<>();
        }
        List<AiChatToolBackupPO> rows = aiChatToolBackupMapper.selectList(
                new QueryWrapper<AiChatToolBackupPO>()
                        .in("turn_id", validIds)
                        .orderByAsc("create_time", "rowid"));
        List<AiChatToolBackupRecord> result = new ArrayList<>(rows.size());
        for (AiChatToolBackupPO po : rows) {
            result.add(toRecord(po));
        }
        return result == null ? Collections.emptyList() : result;
    }

    @Override
    public void updateRestore(String id, String status, String errorMessage, LocalDateTime restoreTime) {
        if (id == null || id.isBlank()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        aiChatToolBackupMapper.updateRestore(id, status, errorMessage,
                restoreTime == null ? now : restoreTime, now);
    }

    private AiChatToolBackupRecord toRecord(AiChatToolBackupPO po) {
        return AiChatToolBackupRecord.builder()
                .id(po.getId())
                .sessionId(po.getSessionId())
                .turnId(po.getTurnId())
                .toolName(po.getToolName())
                .toolCallOrder(po.getToolCallOrder())
                .targetPath(po.getTargetPath())
                .backupRelPath(po.getBackupRelPath())
                .existedBefore(po.getExistedBefore())
                .fileSize(po.getFileSize())
                .beforeSha256(po.getBeforeSha256())
                .afterSha256(po.getAfterSha256())
                .afterSize(po.getAfterSize())
                .afterExisted(po.getAfterExisted())
                .effectKind(po.getEffectKind())
                .metadataBeforeJson(po.getMetadataBeforeJson())
                .metadataAfterJson(po.getMetadataAfterJson())
                .status(po.getStatus())
                .errorMessage(po.getErrorMessage())
                .restoreTime(po.getRestoreTime())
                .createTime(po.getCreateTime())
                .updateTime(po.getUpdateTime())
                .build();
    }
}