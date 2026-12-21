package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.AiAgentConfigResponseDTO;
import net.kick.bis.api.dto.ChatResponseDTO;
import net.kick.bis.api.dto.CreateSessionResponseDTO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRegisterVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRuntime;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

/**
 * 智能体服务 领域模型 / 返回值 → API DTO 的映射。
 *
 * <p>只承接 DTO 组装，不做参数校验与异常处理。
 */
@Component
public class AgentServiceDtoConverter {

    /** 运行态 → 智能体配置摘要；null 入参返回 null */
    public AiAgentConfigResponseDTO toAgentConfigDTO(AiAgentRuntime runtime) {
        if (runtime == null || runtime.getRegister() == null) {
            return null;
        }
        AiAgentRegisterVO register = runtime.getRegister();
        AiAgentConfigResponseDTO agentConfigDTO = new AiAgentConfigResponseDTO();
        BeanUtils.copyProperties(register, agentConfigDTO);
        agentConfigDTO.setConfigRevision(runtime.getRevision());
        return agentConfigDTO;
    }

    /** 创建会话响应：包装领域层返回的会话 ID */
    public CreateSessionResponseDTO toCreateSessionResponseDTO(String sessionId) {
        CreateSessionResponseDTO createSessionResponseDTO = new CreateSessionResponseDTO();
        createSessionResponseDTO.setSessionId(sessionId);
        return createSessionResponseDTO;
    }

    /** 对话响应：包装拼接后的回复全文 */
    public ChatResponseDTO toChatResponseDTO(String content) {
        ChatResponseDTO chatResponseDTO = new ChatResponseDTO();
        chatResponseDTO.setContent(content);
        return chatResponseDTO;
    }
}
