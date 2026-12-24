package net.kick.bis.domain.agent.service.chat;

/*
 * 文件职责：AI 会话服务实现——创建/管理持久化会话、查询轮次历史，并把（多模态）消息转发给 ADK Runner，
 *          同时把每一轮“用户提问 → 助手回答”投影写入 ai_chat_turn（流式/同步共用）。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false；未装配 Runner 时调用会报 NOT_FOUND_AGENT）。
 * 关键依赖：ADK Runner/Session/Event、Google GenAI Content/Part、AgentRuntimeRegistry（取 Runner）、
 *          IAiChatSessionRepository / IAiChatEventRepository / IAiChatTurnRepository。
 * 被谁调用：trigger 模块 AgentServiceController。
 * 数据来源/去向：HTTP 请求 → ChatCommandEntity → ADK 事件流（会话/事件由 SqliteSessionService 写入 ai_chat_session/ai_chat_event）
 *                → 接口返回；轮次投影由本类写入 ai_chat_turn，供前端会话历史回填。
 * 结构说明：无内存会话映射，会话状态全部落库（SQLite），应用重启后仍可按 sessionId 继续对话；
 *          每次 createSession 都新建会话，由前端/调用方自行保存 sessionId。
 */

import com.google.adk.agents.RunConfig;
import com.google.adk.agents.RunConfig.StreamingMode;
import com.google.adk.events.Event;
import com.google.adk.runner.Runner;
import com.google.adk.sessions.Session;
import com.google.adk.utils.CollectionUtils;
import com.google.genai.types.Content;
import com.google.genai.types.Part;
import io.reactivex.rxjava3.core.Flowable;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.adapter.repository.IAiChatEventRepository;
import net.kick.bis.domain.agent.adapter.repository.IAiChatSessionRepository;
import net.kick.bis.domain.agent.adapter.repository.IAiChatTurnRepository;
import net.kick.bis.domain.agent.model.entity.ChatCommandEntity;
import net.kick.bis.domain.agent.model.valobj.AiAgentRegisterVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRuntime;
import net.kick.bis.domain.agent.model.valobj.AiAgentRuntimeStatus;
import net.kick.bis.domain.agent.model.valobj.AiChatSessionRecord;
import net.kick.bis.domain.agent.model.valobj.AiChatTurnRecord;
import net.kick.bis.domain.agent.service.IChatService;
import net.kick.bis.domain.agent.service.runtime.AgentRuntimeRegistry;
import net.kick.bis.types.enums.ResponseCode;
import net.kick.bis.types.exception.AppException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 会话服务实现：基于 ADK Runner（会话服务 = SqliteSessionService）创建会话并转发消息，
 * 支持纯文本与流式两种调用方式，以及会话历史管理（列表 / 轮次 / 重命名 / 逻辑删除）。
 *
 * <p>职责边界：负责会话归属校验、消息组装、轮次投影落库，推理执行完全委托给 ADK Runner。
 * <p>生命周期：Spring 单例（@Service）。
 * <p>线程安全：无可变实例状态；并发控制依赖会话表的 version 乐观锁（SqliteSessionService 内 CAS）。
 * <p>可变状态：无（会话与轮次均在 SQLite 中）。
 */
@Slf4j
@Service
public class ChatService implements IChatService {

    /** 轮次状态：流式输出中 */
    private static final String TURN_STATUS_STREAMING = "streaming";
    /** 轮次状态：正常完成 */
    private static final String TURN_STATUS_COMPLETED = "completed";
    /** 轮次状态：异常失败 */
    private static final String TURN_STATUS_FAILED = "failed";
    /** 轮次状态：调用方中止/取消 */
    private static final String TURN_STATUS_CANCELLED = "cancelled";
    /** 自动生成的会话标题最大长度（按字符截断） */
    private static final int TITLE_MAX_LENGTH = 30;
    /** 手动重命名的会话标题最大长度 */
    private static final int RENAME_TITLE_MAX_LENGTH = 100;
    /** 失败原因最大长度（避免超长堆栈撑爆列） */
    private static final int ERROR_MESSAGE_MAX_LENGTH = 500;

    @Autowired
    private AgentRuntimeRegistry agentRuntimeRegistry;

    @Autowired
    private IAiChatSessionRepository aiChatSessionRepository;

    @Autowired
    private IAiChatEventRepository aiChatEventRepository;

    @Autowired
    private IAiChatTurnRepository aiChatTurnRepository;

    /**
     * 返回当前可用（READY）的智能体运行态列表，按 agentId 排序。
     *
     * @return 运行态列表；没有可用智能体时返回空列表
     */
    @Override
    public List<AiAgentRuntime> queryAiAgentConfigList() {
        return agentRuntimeRegistry.listReady();
    }

    /**
     * 每次调用都新建一个持久化会话，并把会话归属回填到业务侧的 agentId。
     *
     * <p>ADK 的 createSession(appName, userId) 只认识 appName/userId，拿不到业务 agentId，
     * 因此创建成功后调用 bindAgentId 回填；历史会话列表按 (agentId, userId) 查询。
     *
     * @param agentId 智能体 id（用于定位运行实例并绑定到会话）
     * @param userId  用户 id
     * @return 新建的会话 id
     * @throws AppException 智能体未注册或装配失败时抛 NOT_F0UND_AGENT
     * 副作用：向 ai_chat_session 表插入一条空会话，并回填 agent_id。
     */
    @Override
    public String createSession(String agentId, String userId) {
        AiAgentRuntime runtime = requireReadyRuntime(agentId);
        AiAgentRegisterVO register = runtime.getRegister();
        Runner runner = register.getRunner();
        Session session = runner.sessionService()
                .createSession(register.getAppName(), userId)
                .blockingGet();
        String sessionId = session.id();
        aiChatSessionRepository.bindAgentId(sessionId, agentId);
        return sessionId;
    }

    /** 取 READY 运行实例；未加载、已禁用或装配失败时统一返回智能体不可用 */
    private AiAgentRuntime requireReadyRuntime(String agentId) {
        AiAgentRuntime runtime = agentRuntimeRegistry.get(agentId);
        if (runtime == null) {
            throw new AppException(ResponseCode.NOT_F0UND_AGENT);
        }
        if (runtime.getStatus() != AiAgentRuntimeStatus.READY || runtime.getRegister() == null) {
            String detail = StringUtils.isBlank(runtime.getError()) ? "智能体当前不可用" : runtime.getError();
            throw new AppException(ResponseCode.NOT_F0UND_AGENT, "智能体装配失败：" + detail);
        }
        return runtime;
    }

    // ==================================================================================
    // 会话历史管理（Step 2）
    // ==================================================================================

    /**
     * 查询某智能体下某用户的会话列表（只含已有消息的会话），按最后消息时间倒序。
     *
     * @param agentId 智能体 id
     * @param userId  用户 id
     * @return 会话记录列表；没有时返回空列表
     */
    @Override
    public List<AiChatSessionRecord> listSessions(String agentId, String userId) {
        if (StringUtils.isBlank(agentId) || StringUtils.isBlank(userId)) {
            throw new AppException(ResponseCode.PARAM_IS_NULL, "智能体id或用户id为空");
        }
        return aiChatSessionRepository.listByAgentAndUser(agentId, userId);
    }

    /**
     * 查询某会话的全部对话轮次，按时间升序，用于前端回填历史消息。
     *
     * @param sessionId 会话 id
     * @return 轮次记录列表；没有时返回空列表
     */
    @Override
    public List<AiChatTurnRecord> listTurns(String sessionId) {
        if (StringUtils.isBlank(sessionId)) {
            throw new AppException(ResponseCode.PARAM_IS_NULL, "会话id为空");
        }
        return aiChatTurnRepository.listBySessionId(sessionId);
    }

    /**
     * 重命名会话标题。
     *
     * @param sessionId 会话 id
     * @param title     新标题（去首尾空白，超过 100 字截断）
     * @throws AppException 标题为空抛 PARAM_IS_NULL；会话不存在/已删除抛 ILLEGAL_PARAMETER
     * 副作用：更新 ai_chat_session.title
     */
    @Override
    public void renameSession(String sessionId, String title) {
        if (StringUtils.isBlank(sessionId)) {
            throw new AppException(ResponseCode.PARAM_IS_NULL, "会话id为空");
        }
        if (StringUtils.isBlank(title)) {
            throw new AppException(ResponseCode.PARAM_IS_NULL, "会话标题不能为空");
        }
        String normalized = title.trim();
        if (normalized.length() > RENAME_TITLE_MAX_LENGTH) {
            normalized = normalized.substring(0, RENAME_TITLE_MAX_LENGTH);
        }
        if (!aiChatSessionRepository.renameTitle(sessionId, normalized)) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "会话不存在或已删除");
        }
    }

    /**
     * 逻辑删除会话（带归属校验：只能删除自己的会话）。
     *
     * @param sessionId 会话 id
     * @param userId    用户 id（需与会话记录中的 userId 一致）
     * @throws AppException 会话不存在/不属于当前用户/已删除时抛 ILLEGAL_PARAMETER
     * 副作用：逻辑删除 ai_chat_session 一行（事件与轮次保留）
     */
    @Override
    public void deleteSession(String sessionId, String userId) {
        if (StringUtils.isBlank(sessionId)) {
            throw new AppException(ResponseCode.PARAM_IS_NULL, "会话id为空");
        }
        if (StringUtils.isBlank(userId)) {
            throw new AppException(ResponseCode.PARAM_IS_NULL, "用户id为空");
        }
        AiChatSessionRecord record = aiChatSessionRepository.findById(sessionId);
        if (record == null) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "会话不存在或已删除");
        }
        if (!userId.equals(record.getUserId())) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "无权操作该会话");
        }
        if (!aiChatSessionRepository.logicalDelete(sessionId)) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "会话不存在或已删除");
        }
    }

    // ==================================================================================
    // 消息发送
    // ==================================================================================

    /**
     * 发送纯文本消息（会话由服务端按 userId 解析）。
     *
     * @param agentId 智能体 id
     * @param userId  用户 id
     * @param message 文本内容
     * @return 事件文本列表；命令构造失败时返回空列表
     */
    @Override
    public List<String> handleMessage(String agentId, String userId, String message) {
        return handleMessage(ChatCommandEntity.buildChatCommandEntity(agentId, userId, message));
    }

    /**
     * 发送纯文本消息到指定会话。
     *
     * @param agentId   智能体 id
     * @param userId    用户 id
     * @param sessionId 会话 id
     * @param message   文本内容
     * @return 事件文本列表；命令构造失败时返回空列表
     */
    @Override
    public List<String> handleMessage(String agentId, String userId, String sessionId, String message) {
        return handleMessage(ChatCommandEntity.buildChatCommandEntity(agentId, userId, sessionId, message));
    }

    /**
     * 流式发送纯文本消息。
     *
     * @param agentId   智能体 id
     * @param userId    用户 id
     * @param sessionId 会话 id
     * @param message   文本内容
     * @return 事件流；命令构造失败时返回 null
     */
    @Override
    public Flowable<Event> handleMessageStream(String agentId, String userId, String sessionId, String message) {
        return handleMessageStream(ChatCommandEntity.buildChatCommandEntity(agentId, userId, sessionId, message));
    }

    /**
     * 把命令中的文本、内联数据与文件组装为多模态内容，交由 Runner 异步执行并返回事件流。
     *
     * @param chatCommandEntity 会话命令（含 agentId/userId/sessionId 与多模态输入）
     * @return ADK 事件流；入参为 null 时返回 null
     * @throws AppException 智能体未注册、会话 id 缺失或输入内容为空
     * 副作用：订阅事件流即触发模型推理（网络调用）。
     */
    public Flowable<Event> handleMessageStream(ChatCommandEntity chatCommandEntity) {
        // /chatStream 走 SSE 模式：逐片产出 partial 事件，前端才能慢慢显示正文与思考过程
        return executeMessage(chatCommandEntity, StreamingMode.SSE);
    }

    /**
     * 按指定流式模式执行一次会话：SSE 用于流式接口，NONE 用于同步接口（单次返回完整结果）。
     *
     * <p>参数校验在“组装 Flowable”时立即完成（失败同步抛出，由控制器按错误帧/错误码返回）；
     * 真正的落库与推理放在 Flowable.defer 内，确保每次订阅对应一轮独立的 turn 生命周期：
     * 订阅开始写 streaming 投影 → 每个事件喂给收集器 → 完成/失败/取消时回填终态。
     *
     * @param chatCommandEntity 会话命令（含 agentId/userId/sessionId 与多模态输入）
     * @param streamingMode     ADK 流式模式
     * @return ADK 事件流；入参为 null 时返回 null
     * @throws AppException 智能体未注册、会话 id 缺失或输入内容为空
     * 副作用：订阅事件流会写 ai_chat_turn、触发模型推理并由 SessionService 写事件与会话状态。
     */
    private Flowable<Event> executeMessage(ChatCommandEntity chatCommandEntity, StreamingMode streamingMode) {
        if (Objects.isNull(chatCommandEntity)) return null;

        String agentId = chatCommandEntity.getAgentId();
        if (StringUtils.isBlank(agentId)) {
            throw new AppException(ResponseCode.PARAM_IS_NULL, "智能体id为空");
        }

        String userId = chatCommandEntity.getUserId();
        if (StringUtils.isBlank(userId)) {
            throw new AppException(ResponseCode.PARAM_IS_NULL, "用户id为空");
        }

        // 先定位运行实例：Runner 归属于当前运行版本，避免配置热更新后串用旧 Runner
        AiAgentRuntime runtime = requireReadyRuntime(agentId);

        String sessionId = chatCommandEntity.getSessionId();
        if (StringUtils.isBlank(sessionId)) {
            throw new AppException(ResponseCode.PARAM_IS_NULL, "会话id为空，请先调用 createSession 创建会话");
        }
        if (CollectionUtils.isNullOrEmpty(chatCommandEntity.getTexts())
                && CollectionUtils.isNullOrEmpty(chatCommandEntity.getFiles())
                && CollectionUtils.isNullOrEmpty(chatCommandEntity.getInlineDatas())) {
            throw new AppException(ResponseCode.PARAM_IS_NULL, "本次会话输入内容为空");
        }
        List<Part> parts = new ArrayList<>();
        List<ChatCommandEntity.Content.Text> texts = chatCommandEntity.getTexts();
        if (!CollectionUtils.isNullOrEmpty(texts)) {
            texts.forEach(text -> {
                parts.add(Part.fromText(text.getMessage()));
            });
        }

        List<ChatCommandEntity.Content.InlineData> inlineDatas = chatCommandEntity.getInlineDatas();
        if (!CollectionUtils.isNullOrEmpty(inlineDatas)) {
            inlineDatas.forEach(inlineData -> {
                parts.add(Part.fromBytes(inlineData.getBytes(), inlineData.getMimeType()));
            });
        }

        List<ChatCommandEntity.Content.File> files = chatCommandEntity.getFiles();
        if (!CollectionUtils.isNullOrEmpty(files)) {
            files.forEach(file -> {
                parts.add(Part.fromUri(file.getFileUri(), file.getMimeType()));
            });
        }
        Runner runner = runtime.getRegister().getRunner();
        Content content = Content.builder().role("user").parts(parts).build();
        RunConfig runConfig = RunConfig.builder().setStreamingMode(streamingMode).build();
        String userText = buildUserText(chatCommandEntity);

        return Flowable.defer(() -> {
            TurnContext turn = startTurn(sessionId, userId, userText);
            Flowable<Event> stream;
            try {
                stream = runner.runAsync(userId, sessionId, content, runConfig);
            } catch (RuntimeException e) {
                finalizeTurn(turn, TURN_STATUS_FAILED, e.getMessage());
                throw e;
            }
            if (stream == null) {
                finalizeTurn(turn, TURN_STATUS_FAILED, "Runner 返回了空事件流");
                return Flowable.empty();
            }
            return stream
                    .doOnNext(turn.collector::onEvent)
                    .doOnComplete(() -> finalizeTurn(turn, TURN_STATUS_COMPLETED, null))
                    .doOnError(error -> finalizeTurn(turn, TURN_STATUS_FAILED, error.getMessage()))
                    .doOnCancel(() -> finalizeTurn(turn, TURN_STATUS_CANCELLED, null));
        });
    }

    /**
     * 阻塞收集事件流中的所有文本。
     *
     * @param chatCommandEntity 会话命令
     * @return 事件文本列表；事件流为 null 时返回空列表
     * 副作用：阻塞等待模型推理完成（耗时随回复长度增长），并写入轮次投影。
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

    // ==================================================================================
    // 轮次投影（ai_chat_turn）生命周期
    // ==================================================================================

    /**
     * 回合开始：校验会话归属，插入一条 status=streaming 的轮次投影，并在标题为空时用首条用户消息生成标题。
     *
     * @param sessionId 会话 id
     * @param userId    用户 id（需与会话归属一致）
     * @param userText  本轮用户输入文本
     * @return 回合上下文（携带 turnId、开始前最大 seq、文本收集器、终态幂等标记）
     * @throws AppException 会话不存在或不属于当前用户时抛 ILLEGAL_PARAMETER（此时不会创建 turn）
     */
    private TurnContext startTurn(String sessionId, String userId, String userText) {
        AiChatSessionRecord session = aiChatSessionRepository.findById(sessionId);
        if (session == null) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "会话不存在或已删除");
        }
        if (StringUtils.isNotBlank(session.getUserId()) && !userId.equals(session.getUserId())) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "无权操作该会话");
        }
        int seqBefore = aiChatEventRepository.findMaxSeq(sessionId);
        String turnId = UUID.randomUUID().toString();
        AiChatTurnRecord turn = AiChatTurnRecord.builder()
                .id(turnId)
                .sessionId(sessionId)
                .userText(userText)
                .status(TURN_STATUS_STREAMING)
                .stateBeforeJson(session.getStateJson())
                .build();
        aiChatTurnRepository.create(turn);
        // 首轮对话自动生成标题：只在标题为空时写入，不覆盖用户手动重命名的标题
        try {
            aiChatSessionRepository.fillTitleIfBlank(sessionId, buildSessionTitle(userText));
        } catch (Exception e) {
            log.warn("自动生成会话标题失败 sessionId={} error={}", sessionId, e.getMessage());
        }
        return new TurnContext(turnId, sessionId, seqBefore, new TurnTextCollector());
    }

    /**
     * 回合终结（completed / failed / cancelled 三选一）：幂等，多次调用只有第一次生效。
     *
     * <p>定位本轮事件：user_seq = 开始前 maxSeq 之后的第一条 user_message 事件 seq；
     * last_seq = 当前最大 seq（至少不小于开始前 maxSeq）。
     * 落库失败只记日志不抛出，避免“历史投影写失败”破坏已经成功的对话响应。
     *
     * @param turn         回合上下文
     * @param status       终态
     * @param errorMessage 失败原因（非 failed 时传 null）
     */
    private void finalizeTurn(TurnContext turn, String status, String errorMessage) {
        if (!turn.finalized.compareAndSet(false, true)) {
            return;
        }
        try {
            int maxSeq = aiChatEventRepository.findMaxSeq(turn.sessionId);
            int userSeq = aiChatEventRepository.findFirstUserMessageSeqAfter(turn.sessionId, turn.seqBefore);
            AiChatTurnRecord update = AiChatTurnRecord.builder()
                    .id(turn.turnId)
                    .userSeq(userSeq > 0 ? userSeq : null)
                    .lastSeq(Math.max(turn.seqBefore, maxSeq))
                    .assistantText(turn.collector.getAssistantText())
                    .thinkingText(turn.collector.getThinkingText())
                    .status(status)
                    .errorMessage(TURN_STATUS_FAILED.equals(status) ? truncate(errorMessage, ERROR_MESSAGE_MAX_LENGTH) : null)
                    .promptTokens(turn.collector.getPromptTokens())
                    .completionTokens(turn.collector.getCompletionTokens())
                    .finishTime(LocalDateTime.now())
                    .build();
            aiChatTurnRepository.updateResult(update);
        } catch (Exception e) {
            log.error("回填轮次结果失败 turnId={} sessionId={} status={}", turn.turnId, turn.sessionId, status, e);
        }
    }

    /** 单轮对话的运行时上下文（只在一次订阅的调用链内使用） */
    private static final class TurnContext {
        private final String turnId;
        private final String sessionId;
        /** 回合开始前会话的最大事件 seq，用于定位本轮 user_message 事件 */
        private final int seqBefore;
        private final TurnTextCollector collector;
        /** 终态幂等标记：completed / failed / cancelled 只会落库一次 */
        private final AtomicBoolean finalized = new AtomicBoolean(false);

        private TurnContext(String turnId, String sessionId, int seqBefore, TurnTextCollector collector) {
            this.turnId = turnId;
            this.sessionId = sessionId;
            this.seqBefore = seqBefore;
            this.collector = collector;
        }
    }

    /** 从命令实体拼出用户输入文本（文本按换行拼接，图片/文件用占位符标记），用于轮次投影与自动标题 */
    private static String buildUserText(ChatCommandEntity chatCommandEntity) {
        StringBuilder sb = new StringBuilder();
        if (!CollectionUtils.isNullOrEmpty(chatCommandEntity.getTexts())) {
            for (ChatCommandEntity.Content.Text text : chatCommandEntity.getTexts()) {
                if (text == null || StringUtils.isBlank(text.getMessage())) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append(text.getMessage());
            }
        }
        if (!CollectionUtils.isNullOrEmpty(chatCommandEntity.getInlineDatas())) {
            if (sb.length() > 0) sb.append(' ');
            sb.append("[图片]");
        }
        if (!CollectionUtils.isNullOrEmpty(chatCommandEntity.getFiles())) {
            if (sb.length() > 0) sb.append(' ');
            sb.append("[文件]");
        }
        return sb.toString();
    }

    /** 由首条用户消息生成会话默认标题：压缩空白后截取前 30 字，超长加省略号 */
    private static String buildSessionTitle(String userText) {
        if (StringUtils.isBlank(userText)) {
            return "新会话";
        }
        String compact = userText.replaceAll("\\s+", " ").trim();
        if (compact.length() <= TITLE_MAX_LENGTH) {
            return compact;
        }
        return compact.substring(0, TITLE_MAX_LENGTH) + "…";
    }

    /** 安全截断字符串（null 原样返回） */
    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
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