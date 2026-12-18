package net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：写入 VPK 编辑工作区后的文件状态视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 编辑工作区文件状态。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpVpkEditFileInfo {

    /** 条目路径（VPK 中规范大小写） */
    private String path;

    /** 当前工作区内容长度，单位字节 */
    private long sizeBytes;

    /** 会话内已修改文件总数 */
    private int dirtyCount;
}