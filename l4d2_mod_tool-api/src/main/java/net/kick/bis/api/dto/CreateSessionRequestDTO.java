package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“创建智能体会话”接口的请求体，对应 POST /api/v1/createSession。
 * 使用方：trigger 层 AgentServiceController#createSession 接收后校验 userId/agentId 是否为空，
 *        再转交 domain 的 IChatService#createSession。
 */

import lombok.Data;

/**
 * 创建智能体会话请求，需指定智能体与用户标识。
 * <p>
 * JSON 字段来源：前端会话初始化时传入（无后端实体对应，仅在 Controller 中做非空校验后转为
 * IChatService#createSession 的入参）。
 */
@Data
public class CreateSessionRequestDTO {

    // TODO(重构): 本类全部字段无 jakarta.validation 约束（api 模块已引入 jakarta.validation-api），必填校验散落在 Controller 的 StringUtils.isBlank 中，建议用 @NotBlank 声明并由 @Valid 统一校验。

    /** 智能体 ID，必填；与 AiAgentConfigResponseDTO#agentId 对应，用于从会话工厂中定位智能体 */
    private String agentId;

    /** 用户 ID，必填；会话归属者标识，由前端生成/传入，后端不做注册校验 */
    private String userId;

}
