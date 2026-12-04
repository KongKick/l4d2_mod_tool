package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.ProblemScanItemDTO;
import net.kick.bis.api.dto.ProblemScanSessionDTO;
import net.kick.bis.domain.problemScan.model.aggregate.ProblemScanSession;
import net.kick.bis.domain.problemScan.model.entity.ProblemScanItem;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 问题 Mod 查找会话 领域模型 → API DTO 的映射。
 *
 * <p>聚合根没有 setter，DTO 也不能反向构造聚合（状态流转必须走 {@code accept}），
 * 因此这里只做「领域 → DTO」单向映射。
 *
 * <p>status 在 domain 是枚举、DTO 是字符串，显式取 value；
 * 5 个列表与 suspiciousMod 逐项映射，null 视为空列表保证响应稳定。
 */
@Component
public class ProblemScanDtoConverter {

    /**
     * 聚合根 → api DTO。
     *
     * @param session 会话聚合
     * @return 响应 DTO；入参为 null 时返回 null
     */
    public ProblemScanSessionDTO toProblemScanSessionDTO(ProblemScanSession session) {
        if (session == null) {
            return null;
        }
        return ProblemScanSessionDTO.builder()
                .active(session.isActive())
                .status(session.getStatus() == null ? null : session.getStatus().getValue())
                .rootDir(session.getRootDir())
                .round(session.getRound())
                .originalEnabled(toProblemScanItemDTOList(session.getOriginalEnabled()))
                .currentCandidates(toProblemScanItemDTOList(session.getCurrentCandidates()))
                .currentDisabled(toProblemScanItemDTOList(session.getCurrentDisabled()))
                .currentEnabled(toProblemScanItemDTOList(session.getCurrentEnabled()))
                .appliedDisabled(toProblemScanItemDTOList(session.getAppliedDisabled()))
                .suspiciousMod(toProblemScanItemDTO(session.getSuspiciousMod()))
                .startedAt(session.getStartedAt())
                .updatedAt(session.getUpdatedAt())
                .message(session.getMessage())
                .build();
    }

    /**
     * 单个条目 → DTO。
     *
     * <p>DTO 的 size 字段对应领域实体的 size，name 对应 name，直接同名映射；
     * 这里显式构造而不是反射拷贝，避免实体改名后静默丢字段。
     *
     * @param item 排查条目
     * @return 条目 DTO；入参为 null 时返回 null
     */
    private ProblemScanItemDTO toProblemScanItemDTO(ProblemScanItem item) {
        if (item == null) {
            return null;
        }
        return ProblemScanItemDTO.builder()
                .name(item.getName())
                .path(item.getPath())
                .size(item.getSize())
                .lastModified(item.getLastModified())
                .title(item.getTitle())
                .primaryTag(item.getPrimaryTag())
                .secondaryTags(item.getSecondaryTags())
                .build();
    }

    /** 列表映射；null 入参返回空列表 */
    private List<ProblemScanItemDTO> toProblemScanItemDTOList(List<ProblemScanItem> items) {
        List<ProblemScanItemDTO> result = new ArrayList<>();
        if (items == null) {
            return result;
        }
        for (ProblemScanItem item : items) {
            ProblemScanItemDTO dto = toProblemScanItemDTO(item);
            if (dto != null) {
                result.add(dto);
            }
        }
        return result;
    }
}
