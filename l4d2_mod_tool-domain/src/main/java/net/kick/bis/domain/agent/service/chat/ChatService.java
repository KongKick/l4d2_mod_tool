package net.kick.bis.domain.agent.service.chat;

/*
 * 文件职责：AI 会话服务实现——按 agentId 取已装配的 Runner，创建会话并转发（多模态）消息。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false；未装配 Runner 时调用会报 NOT_FOUND_AGENT）。
 * 关键依赖：ADK 的 InMemoryRunner/Session/Event、Google GenAI 的 Content/Part、DefaultArmoryFactory（取 Runner）。
 * 被谁调用：trigger 模块 AgentServiceController。
 * 数据来源/去向：HTTP 请求 → ChatCommandEntity → ADK 事件流 → 接口返回；会话状态保存在 Runner 内存中。
 * 结构说明：Spring 单例，持有 userId→sessionId 的内存映射（进程内状态）。
 */

import com.google.adk.agents.RunConfig;
import com.google.adk.agents.RunConfig.StreamingMode;
import com.google.adk.events.Event;
import com.google.adk.runner.InMemoryRunner;
import com.google.adk.sessions.Session;
import com.google.adk.utils.CollectionUtils;
import com.google.genai.types.Content;
import com.google.genai.types.Part;
import io.reactivex.rxjava3.core.Flowable;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.model.entity.ChatCommandEntity;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRegisterVO;
import net.kick.bis.domain.agent.model.valobj.properties.AiAgentAutoConfigProperties;
import net.kick.bis.domain.agent.service.IChatService;
import net.kick.bis.domain.agent.service.armory.factory.DefaultArmoryFactory;
import net.kick.bis.types.common.Constants;
import net.kick.bis.types.enums.ResponseCode;
import net.kick.bis.types.exception.AppException;
import net.kick.bis.utils.SpringUtil;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话服务实现：基于 ADK 的 InMemoryRunner 创建会话并转发消息，
 * 支持纯文本与流式两种调用方式
 *
 * <p>职责边界：负责会话映射与消息组装，推理执行完全委托给 ADK Runner。
 * <p>生命周期：Spring 单例（@Service）。
 * <p>线程安全：userSessions 是 ConcurrentHashMap，可并发读写；但“先查后建”在 createSession 与
 * handleMessageStream 之间仍存在竞态。
 * <p>可变状态：userSessions 常驻内存，重启即丢失。
 */
@Slf4j
@Service
public class ChatService implements IChatService {

    @Autowired
    private AiAgentAutoConfigProperties aiAgentAutoConfigProperties;


    @Autowired
    private DefaultArmoryFactory defaultArmoryFactory;

    // TODO(重构): 会话映射只以 userId 为键、忽略 agentId —— 同一用户切换智能体会复用另一个 Agent 的 sessionId；
    // 且映射常驻内存、无过期与清理，长期运行会持续累积。建议键改为 (agentId, userId)，并加淘汰策略。
    private final Map<String, String> userSessions = new ConcurrentHashMap<>();

    /**
     * 返回配置表中已启用（is-enabled 不为 false）的 Agent 列表。
     *
     * @return Agent 列表；配置对象或 tables 为空时返回空列表
     */
    @Override
    public List<AiAgentConfigTableVO.Agent> queryAiAgentConfigList() {
        if (Objects.isNull(aiAgentAutoConfigProperties)) return Collections.emptyList();
        Map<String, AiAgentConfigTableVO> tables = aiAgentAutoConfigProperties.getTables();

        if (MapUtils.isEmpty(tables)) return Collections.emptyList();
        return tables.values().stream()
                .filter(Objects::nonNull)
                // 与 AiAgentAutoConfig 装配时的过滤保持一致：is-enabled=false 的配置未装配，不应出现在可选列表里
                .filter(AiAgentConfigTableVO::getIsEnabled)
                .map(AiAgentConfigTableVO::getAgent)
                .filter(Objects::nonNull)
                .toList();
    }

    /**
     * 按用户复用会话：已存在则返回旧会话 id，否则创建新会话。
     *
     * @param agentId 智能体 id（用于定位 Runner）
     * @param userId 用户 id（复用键）
     * @return 会话 id
     * @throws AppException 智能体未注册（NOT_F0UND_AGENT）
     * 副作用：首次调用会在 ADK 会话服务中创建会话，并写入 userSessions。
     */
    @Override
    public String createSession(String agentId, String userId) {
        AiAgentRegisterVO aiAgentRegisterVO = defaultArmoryFactory.getAiAgentRegisterVO(agentId);
        if (Objects.isNull(aiAgentRegisterVO)){
            throw new AppException(ResponseCode.NOT_F0UND_AGENT);
        }
        InMemoryRunner runner = aiAgentRegisterVO.getRunner();
        String appName = aiAgentRegisterVO.getAppName();
        return userSessions.computeIfAbsent(userId, uid -> {
            Session session = runner.sessionService()
                    .createSession(appName, uid)
                    .blockingGet();
            return session.id();
        });
    }

    /**
     * 发送纯文本消息（会话由服务端按 userId 解析）。
     *
     * @param agentId 智能体 id
     * @param userId 用户 id
     * @param message 文本内容
     * @return 事件文本列表；命令构造失败时返回空列表
     */
    @Override
    public List<String> handleMessage(String agentId, String userId, String message) {
        return handleMessage(ChatCommandEntity.buildChatCommandEntity(agentId,userId,message));
    }

    /**
     * 发送纯文本消息到指定会话。
     *
     * @param agentId 智能体 id
     * @param userId 用户 id
     * @param sessionId 会话 id
     * @param message 文本内容
     * @return 事件文本列表；命令构造失败时返回空列表
     */
    @Override
    public List<String> handleMessage(String agentId, String userId, String sessionId, String message) {
        return handleMessage(ChatCommandEntity.buildChatCommandEntity(agentId,userId,sessionId,message));
    }

    /**
     * 流式发送纯文本消息。
     *
     * @param agentId 智能体 id
     * @param userId 用户 id
     * @param sessionId 会话 id
     * @param message 文本内容
     * @return 事件流；命令构造失败时返回 null
     */
    @Override
    public Flowable<Event> handleMessageStream(String agentId, String userId, String sessionId, String message) {
        return handleMessageStream(ChatCommandEntity.buildChatCommandEntity(agentId,userId,sessionId,message));
    }

    /**
     * 把命令中的文本、内联数据与文件组装为多模态内容，交由 Runner 异步执行并返回事件流。
     *
     * @param chatCommandEntity 会话命令（含 agentId/userId/sessionId 与多模态输入）
     * @return ADK 事件流；入参为 null 时返回 null
     * @throws AppException 智能体未注册、会话 id 缺失或输入内容为空
     * 副作用：订阅事件流即触发模型推理（网络调用）。
     */
    public Flowable<Event> handleMessageStream(ChatCommandEntity chatCommandEntity){
        // /chatStream 走 SSE 模式：逐片产出 partial 事件，前端才能慢慢显示正文与思考过程
        return executeMessage(chatCommandEntity, StreamingMode.SSE);
    }

    /**
     * 按指定流式模式执行一次会话：SSE 用于流式接口，NONE 用于同步接口（单次返回完整结果）。
     *
     * @param chatCommandEntity 会话命令（含 agentId/userId/sessionId 与多模态输入）
     * @param streamingMode     ADK 流式模式
     * @return ADK 事件流；入参为 null 时返回 null
     * @throws AppException 智能体未注册、会话 id 缺失或输入内容为空
     * 副作用：订阅事件流即触发模型推理（网络调用）。
     */
    private Flowable<Event> executeMessage(ChatCommandEntity chatCommandEntity, StreamingMode streamingMode){
        if (Objects.isNull(chatCommandEntity)) return null;

        String agentId = chatCommandEntity.getAgentId();
        if (StringUtils.isBlank(agentId)){
            throw new AppException(ResponseCode.PARAM_IS_NULL, "智能体id为空");
        }

        String userId = chatCommandEntity.getUserId();
        if (StringUtils.isBlank(userId)){
            throw new AppException(ResponseCode.PARAM_IS_NULL, "用户id为空");
        }

        String sessionId = chatCommandEntity.getSessionId();
        if (StringUtils.isBlank(sessionId)){
            sessionId = userSessions.get(userId);
            if (StringUtils.isBlank(sessionId)){
                throw new AppException(ResponseCode.PARAM_IS_NULL, "会话id为空");
            }
        }

        AiAgentRegisterVO aiAgentRegisterVO = defaultArmoryFactory.getAiAgentRegisterVO(agentId);
        if (Objects.isNull(aiAgentRegisterVO)){
            throw new AppException(ResponseCode.NOT_F0UND_AGENT);
        }
        if (CollectionUtils.isNullOrEmpty(chatCommandEntity.getTexts())&&CollectionUtils.isNullOrEmpty(chatCommandEntity.getFiles())&&CollectionUtils.isNullOrEmpty(chatCommandEntity.getInlineDatas())){
            throw new AppException(ResponseCode.PARAM_IS_NULL, "本次会话输入内容为空");
        }
        List<Part> parts = new ArrayList<>();
        List<ChatCommandEntity.Content.Text> texts = chatCommandEntity.getTexts();
        if (!CollectionUtils.isNullOrEmpty(texts)){
            texts.forEach(text -> {
                parts.add(Part.fromText(text.getMessage()));
            });
        }

        List<ChatCommandEntity.Content.InlineData> inlineDatas = chatCommandEntity.getInlineDatas();
        if (!CollectionUtils.isNullOrEmpty(inlineDatas)){
            inlineDatas.forEach(inlineData -> {
                parts.add(Part.fromBytes(inlineData.getBytes(),inlineData.getMimeType()));
            });
        }

        List<ChatCommandEntity.Content.File> files = chatCommandEntity.getFiles();
        if (!CollectionUtils.isNullOrEmpty(files)){
            files.forEach(file -> {
                parts.add(Part.fromUri(file.getFileUri(),file.getMimeType()));
            });
        }
        InMemoryRunner runner = aiAgentRegisterVO.getRunner();
        Content content = Content.builder().role("user").parts(parts).build();
        RunConfig runConfig = RunConfig.builder().setStreamingMode(streamingMode).build();

        return runner.runAsync(userId, sessionId, content, runConfig);
    }

    /**
     * 阻塞收集事件流中的所有文本。
     *
     * @param chatCommandEntity 会话命令
     * @return 事件文本列表；事件流为 null 时返回空列表
     * 副作用：阻塞等待模型推理完成（耗时随回复长度增长）。
     */
    @Override
    public List<String> handleMessage(ChatCommandEntity chatCommandEntity) {
        // 同步接口走非流式模式：只拿一条完整响应，避免把流式增量分片与最终聚合重复拼接
        Flowable<Event> eventFlowable = executeMessage(chatCommandEntity, StreamingMode.NONE);
        if (Objects.isNull(eventFlowable)) return Collections.emptyList();
        List<String> outputs = new ArrayList<>();
        eventFlowable.blockingForEach(event -> {
            // 只取正式回答文本：跳过 thought 思考过程以及 Function Call/Response 调试文本
            String text = extractAnswerText(event);
            if (StringUtils.isNotBlank(text)) {
                outputs.add(text);
            }
        });
        return outputs;
    }

    /**
     * 提取事件里的正式回答文本（排除 thought 思考片段、工具调用与工具响应）。
     */
    private static String extractAnswerText(Event event) {
        if (event == null || event.content().isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Part part : event.content().get().parts().orElse(Collections.emptyList())) {
            if (part.text().isPresent() && !part.thought().orElse(false)) {
                sb.append(part.text().get());
            }
        }
        return sb.toString();
    }
}
