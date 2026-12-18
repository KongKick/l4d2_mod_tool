package net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：VPK 编辑会话摘要视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * VPK 编辑会话摘要。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpVpkEditSession {

    /** 会话 ID；可编辑时非空，后续读写、提交、取消耗时用 */
    private String sessionId;

    /** 关联的 VPK 文件名 */
    private String fileName;

    /** 是否允许编辑 */
    private boolean editable;

    /** 不允许编辑时的原因；可编辑时为 null */
    private String editBlockedReason;

    /** 当前工作区已修改的文件数 */
    private int dirtyCount;
}