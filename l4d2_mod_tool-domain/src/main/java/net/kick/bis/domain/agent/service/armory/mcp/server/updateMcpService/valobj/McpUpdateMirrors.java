package net.kick.bis.domain.agent.service.armory.mcp.server.updateMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：下载源列表包装（区分是否已测速）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 下载源列表。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpUpdateMirrors {

    /** 是否已测速（true 时 latencyMs 有效：-1 不可用） */
    private boolean probed;
    /** 下载源列表（GitCode 在首位、其次 GitHub、最后镜像；无安装包时仅返回「自动选择」） */
    @Builder.Default
    private List<McpUpdateMirror> mirrors = new ArrayList<>();
}