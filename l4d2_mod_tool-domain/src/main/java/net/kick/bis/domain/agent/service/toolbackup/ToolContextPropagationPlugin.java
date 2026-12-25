package net.kick.bis.domain.agent.service.toolbackup;

/*
 * 文件职责：ADK 插件——在每次模型调用前把当前轮次/会话 ID 写入 GenerateContentConfig.labels，
 *          供 SimSpringAI 转成 Spring AI ToolContext 传给 FileBackupToolCallback。
 * 所属领域：agent。
 * 关键依赖：ADK BasePlugin/CallbackContext/LlmRequest.Builder、GenerateContentConfig.labels。
 * 被谁调用：ADK Runner 在模型调用前回调本插件的 beforeModelCallback。
 * 数据流：Session.state(__ai_chat_turn_id) + CallbackContext.sessionId() → labels(ai_chat_turn_id/ai_chat_session_id)。
 */

import com.google.adk.agents.CallbackContext;
import com.google.adk.models.LlmRequest;
import com.google.adk.models.LlmResponse;
import com.google.adk.plugins.BasePlugin;
import com.google.genai.types.GenerateContentConfig;
import io.reactivex.rxjava3.core.Maybe;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.toolbackup.ToolBackupContextKeys;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 轮次上下文传播插件。
 */
@Slf4j
@Component
public class ToolContextPropagationPlugin extends BasePlugin {

    public ToolContextPropagationPlugin() {
        super("tool_context_propagation");
    }

    @Override
    public Maybe<LlmResponse> beforeModelCallback(CallbackContext callbackContext, LlmRequest.Builder llmRequest) {
        try {
            if (callbackContext != null && llmRequest != null) {
                Object turnId = callbackContext.state() == null ? null : callbackContext.state().get(ToolBackupContextKeys.STATE_TURN_ID);
                Object agentId = callbackContext.state() == null ? null : callbackContext.state().get(ToolBackupContextKeys.STATE_AGENT_ID);
                String sessionId = callbackContext.sessionId();
                if (turnId != null || sessionId != null || agentId != null) {
                    Map<String, String> labels = new HashMap<>();
                    llmRequest.config().flatMap(GenerateContentConfig::labels).ifPresent(labels::putAll);
                    if (turnId != null) {
                        labels.put(ToolBackupContextKeys.LABEL_TURN_ID, String.valueOf(turnId));
                    }
                    if (sessionId != null) {
                        labels.put(ToolBackupContextKeys.LABEL_SESSION_ID, sessionId);
                    }
                    if (agentId != null) {
                        labels.put(ToolBackupContextKeys.LABEL_AGENT_ID, String.valueOf(agentId));
                    }
                    GenerateContentConfig.Builder builder = llmRequest.config()
                            .map(GenerateContentConfig::toBuilder)
                            .orElseGet(GenerateContentConfig::builder);
                    llmRequest.config(builder.labels(labels).build());
                }
            }
        } catch (Exception e) {
            // 上下文传播失败不能阻断正常对话；工具侧会因缺少 turnId 跳过备份
            log.warn("[ToolBackup] 写入模型请求上下文标签失败 sessionId={} error={}",
                    callbackContext == null ? null : callbackContext.sessionId(), e.getMessage());
        }
        return Maybe.empty();
    }
}