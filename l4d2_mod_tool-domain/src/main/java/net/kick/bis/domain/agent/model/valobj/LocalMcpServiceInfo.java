package net.kick.bis.domain.agent.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 可挂载的本地 MCP 服务（对应一个带 @Tool 方法的 Spring Bean）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LocalMcpServiceInfo {

    /** Bean 名称，对应 tool-mcp-list[].local.name */
    private String name;

    /** 中文展示名称（来自 @McpServiceMeta，未标注时退回 Bean 名） */
    private String displayName;

    /** 一句话主题摘要（来自 @McpServiceMeta） */
    private String summary;

    /** 该服务暴露的工具列表 */
    @Builder.Default
    private List<ToolInfo> tools = new ArrayList<>();

    /**
     * 单个工具的描述。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ToolInfo {
        /** 工具名（@Tool.name） */
        private String name;
        /** 工具说明（@Tool.description） */
        private String description;
    }
}