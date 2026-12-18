package net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— 单个冲突组。
 */

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.util.List;

/**
 * 单个冲突组（AI 工具返回视图）。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpConflictGroup {

    /** 严重级别：CRITICAL / WARNING / INFO */
    private String severity;

    /** 冲突文件总数 */
    private int fileCount;

    /** files 是否被截断（原始结果截断，或超过 20 条只展示前 20 条） */
    private boolean filesTruncated;

    /** 冲突文件路径（VPK 内部相对路径），最多展示前 20 条 */
    private List<String> files;

    /** 涉及本组冲突的 VPK 列表（≥2 个） */
    private List<McpConflictVpk> vpkFiles;
}