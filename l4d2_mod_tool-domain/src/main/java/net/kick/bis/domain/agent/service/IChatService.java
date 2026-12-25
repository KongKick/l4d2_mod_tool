package net.kick.bis.domain.agent.service;

/*
 * 文件职责：AI 会话服务端口——查询智能体列表、创建会话、同步/流式发送消息。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false；启用后会话依赖已装配的 Runner）。
 * 关键依赖：ADK 的 Event/Flowable（流式返回类型直接暴露框架类型）。
 * 被谁调用：trigger 模块 AgentServiceController（HTTP 接口，Spring 注入实现）。
 * 数据来源/去向：HTTP 请求 → ChatCommandEntity → ADK Runner（会话服务 = SqliteSessionService）；返回事件文本/事件流。
 * 结构说明：接口方法既接受散参数也接受命令对象，两种入口并存。
 */

import com.google.adk.events.Event;
import io.reactivex.rxjava3.core.Flowable;
import net.kick.bis.domain.agent.model.entity.ChatCommandEntity;
import net.kick.bis.domain.agent.model.valobj.AiAgentRuntime;
import net.kick.bis.domain.agent.model.valobj.AiChatRewindResult;
import net.kick.bis.domain.agent.model.valobj.AiChatSessionRecord;
import net.kick.bis.domain.agent.model.valobj.AiChatTurnRecord;
import net.kick.bis.domain.agent.model.valobj.ChatRewindMode;

import java.util.List;

/**
 * 会话服务接口：查询智能体列表、创建/管理会话、以同步或流式方式发送消息
 *
 * <p>职责边界：只定义会话能力；实现负责与 Runner/持久化会话服务交互。
 * <p>生命周期：实现为 Spring 单例。
 * <p>线程安全：取决于实现（会话与轮次均持久化到 SQLite，并发写由会话表 version 乐观锁保护）。
 */
public interface IChatService {

    /**
     * 查询当前可用（已启用且装配成功）的智能体运行态列表。
     *
     * @return 可用运行态列表；没有时返回空列表
     */
    List<AiAgentRuntime> queryAiAgentConfigList();

    /**
     * 创建一条新的持久化会话并返回会话 id。
     *
     * @param agentId 智能体 id（用于定位已注册的 Runner，并绑定到会话）
     * @param userId  用户 id
     * @return 新建的会话 id（每次调用都是新会话，不复用旧会话）
     * @throws net.kick.bis.types.exception.AppException 智能体未注册或不可用时抛 NOT_F0UND_AGENT
     * 副作用：在 ai_chat_session 表新增一条会话并回填 agent_id。
     */
    String createSession(String agentId, String userId);

    /**
     * 查询某智能体下某用户的会话列表（只含已有消息的会话），按最后消息时间倒序。
     *
     * @param agentId 智能体 id
     * @param userId  用户 id
     * @return 会话记录列表；没有时返回空列表
     */
    List<AiChatSessionRecord> listSessions(String agentId, String userId);

    /**
     * 查询某会话的全部对话轮次（用户提问 + 助手回答投影），按时间升序。
     *
     * @param sessionId 会话 id
     * @param userId    用户 id（需与会话归属一致，防止仅凭 sessionId 越权读取历史）
     * @return 轮次记录列表；没有时返回空列表
     * @throws net.kick.bis.types.exception.AppException 参数为空、会话不存在或无权操作时抛出
     */
    List<AiChatTurnRecord> listTurns(String sessionId, String userId);

    /**
     * 重命名会话标题。
     *
     * @param sessionId 会话 id
     * @param title     新标题
     * @throws net.kick.bis.types.exception.AppException 参数为空或会话不存在时抛出
     * 副作用：更新 ai_chat_session.title。
     */
    void renameSession(String sessionId, String title);

    /**
     * 逻辑删除会话（带归属校验）。
     *
     * @param sessionId 会话 id
     * @param userId    用户 id
     * @throws net.kick.bis.types.exception.AppException 会话不存在、已删除或不属于该用户时抛出
     * 副作用：逻辑删除 ai_chat_session 一行。
     */
    void deleteSession(String sessionId, String userId);

    /**
     * 回滚某轮次对话（编辑重发 / 重新生成 / 回滚到此）。
     *
     * <p>只回滚“对话层”：截断 ai_chat_event、逻辑删除被丢弃的 ai_chat_turn、回退 session.state；
     * AI 已通过工具产生的外部副作用（文件/配置改动）不在本方法处理范围内。
     *
     * @param sessionId 会话 id
     * @param userId    用户 id（需与会话归属一致）
     * @param turnId    目标轮次 id
     * @param mode      回滚模式：EDIT / REGENERATE / ROLLBACK_TO
     * @return 回滚结果（删除的事件数、轮次数、目标轮次用户提问文本）
     * @throws net.kick.bis.types.exception.AppException 参数为空、会话不存在/无权、轮次不存在、
     *         会话正在生成中（SESSION_BUSY）或回滚模式非法时抛出
     * 副作用：删除 ai_chat_event 行、逻辑删除 ai_chat_turn 行、更新 ai_chat_session 状态与版本。
     */
    AiChatRewindResult rewindTurn(String sessionId, String userId, String turnId, ChatRewindMode mode);

    /**
     * 回滚会话并可选恢复被删除轮次造成的本地文件副作用。
     *
     * @param sessionId    会话 id
     * @param userId       用户 id（需与会话归属一致）
     * @param turnId       目标轮次 id
     * @param mode         回滚模式：EDIT / REGENERATE / ROLLBACK_TO
     * @param restoreFiles 是否按写前快照恢复被删除轮次涉及的文件
     * @return 回滚结果（含文件恢复摘要）
     */
    AiChatRewindResult rewindTurn(String sessionId, String userId, String turnId, ChatRewindMode mode, boolean restoreFiles);

    /**
     * 发送消息（会话由服务端按 userId 解析）。
     *
     * @param agentId 智能体 id
     * @param userId 用户 id
     * @param message 文本内容
     * @return 同步收集到的事件文本列表
     */
    List<String> handleMessage(String agentId, String userId, String message);

    /**
     * 发送消息到指定会话。
     *
     * @param agentId 智能体 id
     * @param userId 用户 id
     * @param sessionId 会话 id
     * @param message 文本内容
     * @return 同步收集到的事件文本列表
     */
    List<String> handleMessage(String agentId, String userId, String sessionId, String message);

    /**
     * 流式发送消息。
     *
     * @param agentId 智能体 id
     * @param userId 用户 id
     * @param sessionId 会话 id
     * @param message 文本内容
     * @return ADK 事件流（订阅方负责消费/取消）
     */
    Flowable<Event> handleMessageStream(String agentId, String userId, String sessionId, String message);

    /**
     * 以命令实体流式发送消息（支持多模态输入）。
     *
     * @param chatCommandEntity 会话命令（null 时实现直接返回 null）
     * @return ADK 事件流；入参为 null 时返回 null
     */
    Flowable<Event> handleMessageStream(ChatCommandEntity chatCommandEntity);

    /**
     * 会话命令实体发送消息（内部阻塞收集事件）。
     *
     * @param chatCommandEntity 会话命令
     * @return 事件文本列表；事件流为 null 时返回空列表
     * 副作用：阻塞等待模型输出完成，耗时随回复长度增长。
     */
    List<String> handleMessage(ChatCommandEntity chatCommandEntity);

}
