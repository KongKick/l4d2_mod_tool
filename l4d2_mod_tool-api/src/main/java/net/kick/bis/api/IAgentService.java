package net.kick.bis.api;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）。
 * 职责：定义 AI 智能体对外接口（配置查询、会话创建、同步对话、流式对话），是前端与后端之间的契约。
 * 使用方：trigger 层 AgentServiceController 实现本接口并暴露 /api/v1 下的 HTTP 端点。
 */

import net.kick.bis.api.dto.*;
import net.kick.bis.api.response.Response;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;

import java.util.List;

/**
 * 智能体服务接口
 * @author xiaofuge bugstack.cn @小傅哥
 * 2026/1/20 08:16
 */

public interface IAgentService {

    /**
     * 查询ai智能体配置信息列表
     * @return
     */
    Response<List<AiAgentConfigResponseDTO>> queryAiAgentConfigList();

    /**
     * 创建会话 返回会话id
     * @param requestDTO
     * @return
     */
    Response<CreateSessionResponseDTO> createSession(CreateSessionRequestDTO requestDTO);

    /**
     * 发起消息会话
     * @param requestDTO
     * @return
     */
    Response<ChatResponseDTO> chat(ChatRequestDTO requestDTO);

    // TODO(重构): chatStream 的接口签名直接依赖 Spring MVC 的 ResponseBodyEmitter，API 契约与 Web 实现耦合；建议返回框架无关的流类型，或把流式接口下沉到 trigger 层。
    /**
     * 发起消息会话
     * @param requestDTO
     * @return
     */
    ResponseBodyEmitter chatStream(ChatRequestDTO requestDTO);

    /**
     * 查询某智能体下某用户的历史会话列表（只含已有消息的会话，按最后消息时间倒序）
     * @param requestDTO agentId、userId 必填
     * @return 会话摘要列表
     */
    Response<List<ChatSessionSummaryDTO>> listChatSessions(ListChatSessionsRequestDTO requestDTO);

    /**
     * 查询某会话的全部对话轮次（用户提问 + 助手回答投影，按时间升序）
     * @param requestDTO sessionId 必填
     * @return 轮次列表
     */
    Response<List<ChatTurnDTO>> listSessionTurns(ChatSessionIdRequestDTO requestDTO);

    /**
     * 重命名会话标题
     * @param requestDTO sessionId、title 必填
     * @return 是否成功
     */
    Response<Boolean> renameChatSession(RenameChatSessionRequestDTO requestDTO);

    /**
     * 逻辑删除会话（需 userId 与会话归属一致）
     * @param requestDTO sessionId、userId 必填
     * @return 是否成功
     */
    Response<Boolean> deleteChatSession(DeleteChatSessionRequestDTO requestDTO);

    /**
     * 回滚会话到指定轮次（编辑重发 / 重新生成 / 回滚到此）
     * @param requestDTO sessionId、userId、turnId、mode 必填
     * @return 回滚结果（删除的事件数、轮次数、目标轮用户提问文本）
     */
    Response<RewindChatSessionResponseDTO> rewindChatSession(RewindChatSessionRequestDTO requestDTO);

}
