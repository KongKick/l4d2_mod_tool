package net.kick.bis.domain.agent.service.armory.mcp.server.modVpkContentMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：VPK 内部单个条目的路径与大小摘要。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * VPK 内部条目摘要。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpVpkContentEntry {

    /** VPK 内部相对路径（统一使用 / 分隔） */
    private String path;

    /** 条目完整大小，单位字节 */
    private long sizeBytes;

    /** 是否位于外部归档（xxx_001.vpk）；外部条目只展示、不读取 */
    private boolean external;
}