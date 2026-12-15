package net.kick.bis.infrastructure.adapter.repository;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.problemScan.adapter.repository.IProblemScanRepository;
import net.kick.bis.domain.problemScan.model.aggregate.ProblemScanSession;
import net.kick.bis.domain.problemScan.model.entity.ProblemScanItem;
import net.kick.bis.infrastructure.dao.mapper.ProblemScanItemMapper;
import net.kick.bis.infrastructure.dao.mapper.ProblemScanSessionMapper;
import net.kick.bis.infrastructure.dao.po.ProblemScanItemPO;
import net.kick.bis.infrastructure.dao.po.ProblemScanSessionPO;
import net.kick.bis.types.enums.ProblemScanItemListEnum;
import net.kick.bis.types.enums.ProblemScanStatusEnum;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 问题 Mod 排查会话仓储的 SQLite 实现。
 *
 * <p>主表一行表示会话，明细表按 list_type 存 6 组条目；
 * 保存时先整体软删旧明细再重写，保证「整份会话覆盖」的语义。
 * PO 与领域对象之间的转换集中在本类，不扩散到 domain。
 */
@Slf4j
@Component
public class ProblemScanRepositoryImpl implements IProblemScanRepository {

    /** 全局唯一会话的主键 */
    private static final String SESSION_ID = "current";

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };

    @Autowired
    private ProblemScanSessionMapper sessionMapper;

    @Autowired
    private ProblemScanItemMapper itemMapper;

    @Autowired
    private ObjectMapper objectMapper;

    @Override
    public ProblemScanSession find() {
        ProblemScanSessionPO sessionPO = sessionMapper.selectById(SESSION_ID);
        if (sessionPO == null) {
            return null;
        }
        Map<String, List<ProblemScanItem>> grouped = groupItems(itemMapper.findBySession(SESSION_ID));
        ProblemScanItem suspicious = null;
        String suspiciousKey = sessionPO.getSuspiciousFileName();
        if (suspiciousKey != null) {
            for (ProblemScanItem item : grouped.getOrDefault(ProblemScanItemListEnum.SUSPICIOUS.getValue(), List.of())) {
                if (suspiciousKey.equalsIgnoreCase(item.getName())) {
                    suspicious = item;
                    break;
                }
            }
        }
        // 聚合根不做业务校验，避免历史数据导致界面打不开
        return ProblemScanSession.restore(
                parseStatus(sessionPO.getStatus()),
                sessionPO.getRootDir(),
                sessionPO.getRound() == null ? 0 : sessionPO.getRound(),
                grouped.getOrDefault(ProblemScanItemListEnum.ORIGINAL_ENABLED.getValue(), new ArrayList<>()),
                grouped.getOrDefault(ProblemScanItemListEnum.CURRENT_CANDIDATES.getValue(), new ArrayList<>()),
                grouped.getOrDefault(ProblemScanItemListEnum.CURRENT_DISABLED.getValue(), new ArrayList<>()),
                grouped.getOrDefault(ProblemScanItemListEnum.CURRENT_ENABLED.getValue(), new ArrayList<>()),
                grouped.getOrDefault(ProblemScanItemListEnum.APPLIED_DISABLED.getValue(), new ArrayList<>()),
                suspicious,
                sessionPO.getStartedAt(),
                sessionPO.getUpdatedAt(),
                sessionPO.getMessage());
    }

    @Override
    public void save(ProblemScanSession session) {
        LocalDateTime now = LocalDateTime.now();
        sessionMapper.upsert(ProblemScanSessionPO.builder()
                .sessionId(SESSION_ID)
                .status(session.getStatus() == null ? ProblemScanStatusEnum.NONE.getValue() : session.getStatus().getValue())
                .rootDir(session.getRootDir())
                .round(session.getRound())
                .suspiciousFileName(session.getSuspiciousMod() == null ? null : session.getSuspiciousMod().getName())
                .message(session.getMessage())
                .startedAt(session.getStartedAt())
                .updatedAt(session.getUpdatedAt())
                .createTime(now)
                .updateTime(now)
                .build());

        itemMapper.softDeleteBySession(SESSION_ID, now);
        writeItems(ProblemScanItemListEnum.ORIGINAL_ENABLED, session.getOriginalEnabled(), now);
        writeItems(ProblemScanItemListEnum.CURRENT_CANDIDATES, session.getCurrentCandidates(), now);
        writeItems(ProblemScanItemListEnum.CURRENT_DISABLED, session.getCurrentDisabled(), now);
        writeItems(ProblemScanItemListEnum.CURRENT_ENABLED, session.getCurrentEnabled(), now);
        writeItems(ProblemScanItemListEnum.APPLIED_DISABLED, session.getAppliedDisabled(), now);
        if (session.getSuspiciousMod() != null) {
            writeItems(ProblemScanItemListEnum.SUSPICIOUS, List.of(session.getSuspiciousMod()), now);
        }
    }

    @Override
    public void delete() {
        LocalDateTime now = LocalDateTime.now();
        // 不用 deleteById：MP 的 deleteById(Serializable) 是接口 default 方法，native 下代理无法分发
        sessionMapper.delete(new QueryWrapper<ProblemScanSessionPO>().eq("session_id", SESSION_ID));
        itemMapper.softDeleteBySession(SESSION_ID, now);
    }

    @Override
    public boolean isEmpty() {
        return sessionMapper.selectCount(null) == 0;
    }

    private void writeItems(ProblemScanItemListEnum listType, List<ProblemScanItem> items, LocalDateTime now) {
        if (items == null || items.isEmpty()) {
            return;
        }
        for (int i = 0; i < items.size(); i++) {
            ProblemScanItem item = items.get(i);
            if (item == null) {
                continue;
            }
            itemMapper.insert(ProblemScanItemPO.builder()
                    .sessionId(SESSION_ID)
                    .listType(listType.getValue())
                    .sortNo(i)
                    .fileName(item.getName())
                    .filePath(item.getPath())
                    .sizeBytes(item.getSize())
                    .lastModified(item.getLastModified())
                    .title(item.getTitle())
                    .primaryTag(item.getPrimaryTag())
                    .secondaryTags(writeSecondary(item.getSecondaryTags()))
                    .createTime(now)
                    .updateTime(now)
                    .build());
        }
    }

    private Map<String, List<ProblemScanItem>> groupItems(List<ProblemScanItemPO> rows) {
        Map<String, List<ProblemScanItem>> grouped = new LinkedHashMap<>();
        for (ProblemScanItemPO po : rows) {
            grouped.computeIfAbsent(po.getListType(), key -> new ArrayList<>()).add(toItem(po));
        }
        return grouped;
    }

    private ProblemScanItem toItem(ProblemScanItemPO po) {
        return new ProblemScanItem(
                po.getFileName(),
                po.getFilePath(),
                po.getSizeBytes(),
                po.getLastModified(),
                po.getTitle(),
                po.getPrimaryTag(),
                parseSecondary(po.getSecondaryTags()));
    }

    private ProblemScanStatusEnum parseStatus(String value) {
        if (value == null || value.isBlank()) {
            return ProblemScanStatusEnum.NONE;
        }
        try {
            return ProblemScanStatusEnum.fromValue(value);
        } catch (IllegalArgumentException e) {
            log.warn("problem_scan_session.status 未知，按 NONE 处理: {}", value);
            return ProblemScanStatusEnum.NONE;
        }
    }

    private List<String> parseSecondary(String json) {
        if (json == null || json.isBlank()) {
            return new ArrayList<>();
        }
        try {
            List<String> parsed = objectMapper.readValue(json, STRING_LIST);
            return parsed == null ? new ArrayList<>() : new ArrayList<>(parsed);
        } catch (Exception e) {
            log.warn("problem_scan_item.secondary_tags 解析失败，按空列表处理: {}", json, e);
            return new ArrayList<>();
        }
    }

    private String writeSecondary(List<String> tags) {
        try {
            return objectMapper.writeValueAsString(tags == null ? List.of() : tags);
        } catch (Exception e) {
            throw new IllegalStateException("排查条目标签序列化失败: " + e.getMessage(), e);
        }
    }
}
