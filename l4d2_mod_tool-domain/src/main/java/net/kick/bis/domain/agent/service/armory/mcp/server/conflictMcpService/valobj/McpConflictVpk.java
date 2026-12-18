package net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— 冲突组中涉及的单个 VPK。
 */

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/**
 * 冲突组涉及的 VPK 摘要（AI 工具返回视图）。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpConflictVpk {

    /** VPK 文件名（含扩展名） */
    private String name;

    /** Mod 标题（取不到时为文件名） */
    private String title;

    /** VPK 绝对路径，后续预览/编辑冲突文件时作为 vpkPath 传入 */
    private String path;

    /** 所在位置：root / disabled / workshop */
    private String location;
}