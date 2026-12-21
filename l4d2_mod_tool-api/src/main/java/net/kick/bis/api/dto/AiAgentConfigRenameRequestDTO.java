package net.kick.bis.api.dto;

import lombok.Data;

/**
 * 修改智能体展示名称请求（POST /api/v1/aiAgent/configs/{agentId}/name）。
 * 仅允许修改展示名称，agentId 由路径决定且不可变更。
 */
@Data
public class AiAgentConfigRenameRequestDTO {

    /** 新的展示名称 */
    private String agentName;

    /** 前端读取到的配置版本号，用于并发保护 */
    private Integer expectedRevision;
}