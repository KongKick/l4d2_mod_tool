package net.kick.bis.api.dto;

import lombok.Data;

import java.util.List;

/**
 * 智能体配置候选项（GET /api/v1/aiAgent/options）。
 */
@Data
public class AiAgentConfigOptionsDTO {

    /** 容器中可挂载的本地 MCP 服务（带 @Tool 方法的 Bean） */
    private List<McpServiceDTO> localMcpServices;

    /** 容器中的 ADK 插件 Bean 名 */
    private List<String> pluginNames;

    /**
     * 本地 MCP 服务项。
     */
    @Data
    public static class McpServiceDTO {
        /** Bean 名，对应 local.name */
        private String name;
        /** 中文展示名称 */
        private String displayName;
        /** 一句话主题摘要 */
        private String summary;
        /** 该服务暴露的工具 */
        private List<McpToolDTO> tools;
    }

    /**
     * MCP 工具摘要。
     */
    @Data
    public static class McpToolDTO {
        /** 工具名 */
        private String name;
        /** 工具说明 */
        private String description;
    }
}