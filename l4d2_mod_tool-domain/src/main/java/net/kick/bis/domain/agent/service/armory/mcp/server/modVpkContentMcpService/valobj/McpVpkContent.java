package net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：VPK 内容目录的精简视图，条目列表最多返回 150 条。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * VPK 内容目录摘要。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpVpkContent {

    /** VPK 格式版本（1 或 2） */
    private int version;

    /** 目录树中的条目总数（完整数量） */
    private int fileCount;

    /** 全部条目总大小，单位字节 */
    private long totalBytes;

    /** 当前是否允许进入编辑会话（仅 v1 单卷支持） */
    private boolean editable;

    /** 不允许编辑时的原因；可编辑时为 null */
    private String editBlockedReason;

    /** 服务层是否因为条目过多只返回了前一部分 */
    private boolean serviceTruncated;

    /** 命中 pathKeyword 过滤（未传则全部）的条目数（基于服务层返回的条目） */
    private int matchedCount;

    /** 本次返回的条目数 */
    private int entriesReturned;

    /** 条目列表是否被截断（服务层截断或超过返回上限） */
    private boolean entriesTruncated;

    /** 扁平条目列表（最多 150 条） */
    @Builder.Default
    private List<McpVpkContentEntry> entries = new ArrayList<>();
}