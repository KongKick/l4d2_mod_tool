package net.kick.bis.domain.agent.service;

/*
 * 文件职责：AI 会话服务端口——查询智能体列表、创建会话、同步/流式发送消息。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false；启用后会话依赖已装配的 Runner）。
 * 关键依赖：ADK 的 Event/Flowable（流式返回类型直接暴露框架类型）。
 * 被谁调用：trigger 模块 AgentServiceController（HTTP 接口，Spring 注入实现）。
 * 数据来源/去向：HTTP 请求 → ChatCommandEntity → InMemoryRunner；返回事件文本/事件流。
 * 结构说明：接口方法既接受散参数也接受命令对象，两种入口并存。
 */

import com.google.adk.events.Event;
import io.reactivex.rxjava3.core.Flowable;
import net.kick.bis.domain.agent.model.entity.ChatCommandEntity;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;

import java.util.List;

/**
 * 会话服务接口：查询智能体列表、创建会话，并以同步或流式方式发送消息
 *
 * <p>职责边界：只定义会话能力；实现负责与服务端 Runner/会话映射。
 * <p>生命周期：实现为 Spring 单例。
 * <p>线程安全：取决于实现（实现内用 ConcurrentHashMap 保存 userId→sessionId）。
 */
public interface IChatService {

    /**
     * 查询智能体信息列表（直接来自配置表，不查询运行状态）。
     *
     * @return 配置表中的 Agent 列表；配置为空时返回空列表
     */
    List<AiAgentConfigTableVO.Agent> queryAiAgentConfigList();

    /**
     * 创建会话返回会话 id。
     *
     * @param agentId 智能体 id（用于定位已注册的 Runner）
     * @param userId 用户 id（复用键）
     * @return 会话 id；同一 userId 已存在会话时返回旧 id
     * @throws net.kick.bis.types.exception.AppException 智能体未注册时抛 NOT_F0UND_AGENT
     * 副作用：首次调用会在 Runner 的会话服务中创建会话。
     */
    String createSession(String agentId, String userId);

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
