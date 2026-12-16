package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：GET /api/v1/mods/vpk/entries 的 Response.data，描述 VPK 版本、统计与扁平条目。
 * 使用方：trigger 层 ModVpkContentController，由 VpkDtoConverter 从 domain.VpkContent 映射。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/** VPK 浏览内容响应 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkContentResponseDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** VPK 格式版本 1/2 */
    private Integer version;
    /** 目录树条目总数 */
    private Integer fileCount;
    /** 全部条目总大小 */
    private Long totalBytes;
    /** 是否允许进入编辑会话 */
    private Boolean editable;
    /** 不允许编辑的原因 */
    private String editBlockedReason;
    /** 是否因为条目过多只返回了前一部分 */
    private Boolean truncated;
    /** 扁平条目列表，前端按 path 建树 */
    private List<VpkEntryDTO> entries;
}