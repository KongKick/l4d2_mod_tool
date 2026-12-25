package net.kick.bis.domain.agent.service.toolbackup;

/*
 * 文件职责：工具上下文传递与备份状态常量。
 * 所属领域：agent。
 *
 * 数据流：
 *   ChatService --runAsync stateDelta--> ADK Session.state / CallbackContext.state
 *   ToolContextPropagationPlugin --GenerateContentConfig.labels--> SimSpringAI
 *   SimSpringAI --OpenAiChatOptions.toolContext--> Spring AI ToolContext
 *   FileBackupToolCallback --读取 ToolContext--> ToolFileBackupService
 */

/**
 * 轮次上下文在 ADK → Spring AI 工具回调链路中的键名常量。
 */
public final class ToolBackupContextKeys {

    /** ChatService 通过 Runner.runAsync stateDelta 写入 ADK state 的当前轮次 ID 键 */
    public static final String STATE_TURN_ID = "__ai_chat_turn_id";

    /** ChatService 通过 Runner.runAsync stateDelta 写入 ADK state 的当前智能体 ID 键（供工作流编排工具识别“自身”） */
    public static final String STATE_AGENT_ID = "__ai_chat_agent_id";

    /** ADK beforeModelCallback 写入 GenerateContentConfig.labels 的轮次 ID 键 */
    public static final String LABEL_TURN_ID = "ai_chat_turn_id";

    /** ADK beforeModelCallback 写入 GenerateContentConfig.labels 的会话 ID 键 */
    public static final String LABEL_SESSION_ID = "ai_chat_session_id";

    /** ADK beforeModelCallback 写入 GenerateContentConfig.labels 的智能体 ID 键 */
    public static final String LABEL_AGENT_ID = "ai_chat_agent_id";

    /** Spring AI ToolContext 中携带轮次 ID 的键 */
    public static final String TOOL_CONTEXT_TURN_ID = "aiChatTurnId";

    /** Spring AI ToolContext 中携带会话 ID 的键 */
    public static final String TOOL_CONTEXT_SESSION_ID = "aiChatSessionId";

    /** Spring AI ToolContext 中携带智能体 ID 的键 */
    public static final String TOOL_CONTEXT_AGENT_ID = "aiChatAgentId";

    private ToolBackupContextKeys() {
    }
}