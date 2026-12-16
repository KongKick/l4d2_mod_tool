package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：VPK 编辑会话摘要。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** VPK 编辑会话 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkEditSessionResponseDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 会话 ID；不可编辑时为 null */
    private String sessionId;
    /** VPK 文件名 */
    private String fileName;
    /** 是否可编辑 */
    private Boolean editable;
    /** 不可编辑原因 */
    private String editBlockedReason;
    /** 工作区脏文件数 */
    private Integer dirtyCount;
}