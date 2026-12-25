package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.AiAgentConfigResponseDTO;
import net.kick.bis.api.dto.ChatResponseDTO;
import net.kick.bis.api.dto.ChatSessionSummaryDTO;
import net.kick.bis.api.dto.ChatTurnDTO;
import net.kick.bis.api.dto.CreateSessionResponseDTO;
import net.kick.bis.api.dto.FileRestoreConflictDTO;
import net.kick.bis.api.dto.RewindChatSessionResponseDTO;
import net.kick.bis.api.dto.RewindFileRestoreDTO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRegisterVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRuntime;
import net.kick.bis.domain.agent.model.valobj.AiChatFileRestoreResult;
import net.kick.bis.domain.agent.model.valobj.AiChatRewindResult;
import net.kick.bis.domain.agent.model.valobj.AiChatSessionRecord;
import net.kick.bis.domain.agent.model.valobj.AiChatTurnRecord;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;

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

    /** 会话记录 → 会话摘要 DTO；null 入参返回 null */
    public ChatSessionSummaryDTO toChatSessionSummaryDTO(AiChatSessionRecord record) {
        if (record == null) {
            return null;
        }
        ChatSessionSummaryDTO dto = new ChatSessionSummaryDTO();
        dto.setSessionId(record.getSessionId());
        dto.setTitle(record.getTitle());
        dto.setEventCount(record.getEventCount());
        dto.setLastMessageAt(record.getLastMessageAt());
        dto.setCreatedAt(toEpochMilli(record.getCreateTime()));
        return dto;
    }

    /** 轮次记录 → 轮次 DTO；null 入参返回 null */
    public ChatTurnDTO toChatTurnDTO(AiChatTurnRecord record) {
        if (record == null) {
            return null;
        }
        ChatTurnDTO dto = new ChatTurnDTO();
        dto.setTurnId(record.getId());
        dto.setUserText(record.getUserText());
        dto.setAssistantText(record.getAssistantText());
        dto.setThinkingText(record.getThinkingText());
        dto.setStatus(record.getStatus());
        dto.setErrorMessage(record.getErrorMessage());
        dto.setPromptTokens(record.getPromptTokens());
        dto.setCompletionTokens(record.getCompletionTokens());
        dto.setCreatedAt(toEpochMilli(record.getCreateTime()));
        dto.setFinishTime(toEpochMilli(record.getFinishTime()));
        return dto;
    }

    /** LocalDateTime → epoch 毫秒（按系统默认时区，与 SQLite 中存储的本地时间一致）；null 原样返回 null */
    private static Long toEpochMilli(LocalDateTime time) {
        if (time == null) {
            return null;
        }
        return time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    /** 回滚结果 + 会话 ID → 回滚响应 DTO */
    public RewindChatSessionResponseDTO toRewindChatSessionResponseDTO(String sessionId, AiChatRewindResult result) {
        RewindChatSessionResponseDTO dto = new RewindChatSessionResponseDTO();
        dto.setSessionId(sessionId);
        if (result != null) {
            dto.setUserText(result.getUserText());
            dto.setRemovedEventCount(result.getRemovedEventCount());
            dto.setRemovedTurnCount(result.getRemovedTurnCount());
            dto.setFileRestore(toFileRestoreDTO(result.getFileRestore()));
        }
        return dto;
    }

    /** 文件恢复领域结果 → API DTO；null 入参返回 null */
    private RewindFileRestoreDTO toFileRestoreDTO(AiChatFileRestoreResult result) {
        if (result == null) {
            return null;
        }
        RewindFileRestoreDTO dto = new RewindFileRestoreDTO();
        dto.setRestoredCount(result.getRestoredCount());
        dto.setDeletedCount(result.getDeletedCount());
        dto.setSkippedCount(result.getSkippedCount());
        dto.setFailedCount(result.getFailedCount());
        dto.setMetadataRestoredCount(result.getMetadataRestoredCount());
        dto.setMetadataFailedCount(result.getMetadataFailedCount());
        dto.setUnsupportedCount(result.getUnsupportedCount());
        if (result.getWarnings() != null) {
            dto.setWarnings(new java.util.ArrayList<>(result.getWarnings()));
        }
        dto.setErrorMessage(result.getErrorMessage());
        if (result.getConflicts() != null) {
            dto.setConflicts(result.getConflicts().stream()
                    .map(c -> new FileRestoreConflictDTO(c.getPath(), c.getReason()))
                    .toList());
        }
        return dto;
    }
}
