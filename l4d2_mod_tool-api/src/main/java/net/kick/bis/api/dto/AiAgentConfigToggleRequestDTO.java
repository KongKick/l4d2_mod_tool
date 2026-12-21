package net.kick.bis.api.dto;

import lombok.Data;

/**
 * 切换智能体启用状态请求（POST /api/v1/aiAgent/configs/{agentId}/enabled）。
 */
@Data
public class AiAgentConfigToggleRequestDTO {

    /** 目标启用状态 */
    private Boolean enabled;

    /** 前端读取到的配置版本号，用于并发保护 */
    private Integer expectedRevision;
}