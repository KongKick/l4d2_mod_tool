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
import net.kick.bis.domain.agent.model.valobj.AiAgentRuntime;
import net.kick.bis.domain.agent.model.valobj.AiAgentRuntimeStatus;
import net.kick.bis.domain.agent.model.valobj.AiChatFileRestoreResult;
import net.kick.bis.domain.agent.model.valobj.AiChatRewindResult;
import net.kick.bis.domain.agent.model.valobj.AiChatSessionRecord;
import net.kick.bis.domain.agent.model.valobj.AiChatTurnRecord;
import net.kick.bis.domain.agent.model.valobj.ChatRewindMode;
import net.kick.bis.domain.agent.service.IChatService;
import net.kick.bis.domain.agent.service.runtime.AgentRuntimeRegistry;
import net.kick.bis.domain.agent.service.toolbackup.ToolBackupContextKeys;
import net.kick.bis.domain.agent.service.toolbackup.ToolFileBackupService;
import net.kick.bis.types.enums.ResponseCode;
import net.kick.bis.types.exception.AppException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 会话服务实现：基于 ADK Runner（会话服务 = SqliteSessionService）创建会话并转发消息，
 * 支持纯文本与流式两种调用方式，以及会话历史管理（列表 / 轮次 / 重命名 / 逻辑删除 / 回滚）。
 *
 * <p>职责边界：负责会话归属校验、消息组装、轮次投影落库、会话回滚编排，推理执行完全委托给 ADK Runner。
 * <p>生命周期：Spring 单例（@Service）。
 * <p>线程安全：activeSessions 是会话级互斥表（同一 sessionId 同时只允许一轮生成或一次回滚）；
 * 跨进程/写库一致性仍由会话表 version 乐观锁（SqliteSessionService 内 CAS）兜底。
 * <p>可变状态：activeSessions（仅在会话流式生成期间有值，回合终结即移除）。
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

    @Autowired
    private ToolFileBackupService toolFileBackupService;

    /**
     * 会话级互斥表：key = sessionId，value 仅作占位。
     * 流式回合在 Flowable.defer 订阅时 putIfAbsent，进入终态（完成/失败/取消）后在 finalizeTurn 中释放；
     * 回滚 / 删除会话前先检查，避免与正在生成的回合交错写同一会话。
     */
    private final Map<String, Boolean> activeSessions = new ConcurrentHashMap<>();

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
        Runner runner = runtime.getRegister().getRunner();
        // 以 Runner 实际使用的 appName 建会话：Runner 装配时可能把历史非法 appName（如含连字符）规范化，
        // 若继续用配置原始值会导致后续 getSession 因 appName 不匹配而找不到会话。
        Session session = runner.sessionService()
                .createSession(runner.appName(), userId)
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
     * <p>带 userId 归属校验：会话不存在/已删除或不属于当前用户时抛 ILLEGAL_PARAMETER，防止仅凭 sessionId 越权读取历史。
     *
     * @param sessionId 会话 id
     * @param userId    用户 id（需与会话归属一致）
     * @return 轮次记录列表；没有时返回空列表
     * @throws AppException 参数为空、会话不存在或无权操作时抛出
     */
    @Override
    public List<AiChatTurnRecord> listTurns(String sessionId, String userId) {
        if (StringUtils.isBlank(sessionId)) {
            throw new AppException(ResponseCode.PARAM_IS_NULL, "会话id为空");
        }
        if (StringUtils.isBlank(userId)) {
            throw new AppException(ResponseCode.PARAM_IS_NULL, "用户id为空");
        }
        AiChatSessionRecord session = aiChatSessionRepository.findById(sessionId);
        if (session == null) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "会话不存在或已删除");
        }
        if (StringUtils.isNotBlank(session.getUserId()) && !userId.equals(session.getUserId())) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "无权操作该会话");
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
        if (activeSessions.containsKey(sessionId)) {
            throw new AppException(ResponseCode.SESSION_BUSY, "会话正在生成中，暂不能删除");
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
        // 逻辑删除的会话不再可回滚/恢复，清理其磁盘备份文件释放空间（失败只记日志，不影响删除结果）
        if (toolFileBackupService != null) {
            try {
                toolFileBackupService.cleanupSessionBackups(sessionId);
            } catch (Exception e) {
                log.warn("清理会话备份文件失败 sessionId={} error={}", sessionId, e.getMessage());
            }
        }
    }

    /**
     * 回滚某轮次对话（编辑重发 / 重新生成 / 回滚到此）。
     *
     * <p>核心是“截断点”的选择：
     * <ul>
     *   <li>EDIT / REGENERATE：保留 seq &lt; 目标轮次 user_seq 的事件，状态还原到目标轮次的 state_before_json，
     *       逻辑删除目标轮次及之后的全部 turn；区别只在调用方随后发送的是“编辑后的文本”还是“原文本”；</li>
     *   <li>ROLLBACK_TO：保留 seq ≤ 目标轮次 last_seq 的事件，状态还原到下一轮次的 state_before_json
     *       （即目标轮次结束时的状态；目标轮是最后一轮时保持当前状态），逻辑删除目标轮次之后的 turn。</li>
     * </ul>
     *
     * @param sessionId 会话 id
     * @param userId    用户 id（需与会话归属一致）
     * @param turnId    目标轮次 id
     * @param mode      回滚模式
     * @return 回滚结果（删除的事件数、轮次数、目标轮次用户提问文本）
     * @throws AppException 参数为空、模式非法、会话不存在/无权、轮次不存在、会话正在生成中时抛出
     * 副作用：同一事务内删事件、逻辑删轮次、回退会话状态并递增 version
     */
    @Override
    public AiChatRewindResult rewindTurn(String sessionId, String userId, String turnId, ChatRewindMode mode) {
        return rewindTurn(sessionId, userId, turnId, mode, false);
    }

    /**
     * 回滚某轮次对话，并可选恢复被删除轮次造成的本地文件副作用。
     *
     * @param restoreFiles true 时按 ai_chat_tool_backup 中记录的最早写前快照恢复文件；false 只回滚对话层
     */
    @Override
    public AiChatRewindResult rewindTurn(String sessionId, String userId, String turnId, ChatRewindMode mode, boolean restoreFiles) {
        if (StringUtils.isBlank(sessionId)) {
            throw new AppException(ResponseCode.PARAM_IS_NULL, "会话id为空");
        }
        if (StringUtils.isBlank(userId)) {
            throw new AppException(ResponseCode.PARAM_IS_NULL, "用户id为空");
        }
        if (StringUtils.isBlank(turnId)) {
            throw new AppException(ResponseCode.PARAM_IS_NULL, "轮次id为空");
        }
        if (mode == null) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "不支持的回滚模式");
        }
        // 会话正在流式生成时不允许回滚，避免“删事件”和“写事件”交错
        if (activeSessions.containsKey(sessionId)) {
            throw new AppException(ResponseCode.SESSION_BUSY, "会话正在生成中，暂不能回滚");
        }
        AiChatSessionRecord session = aiChatSessionRepository.findById(sessionId);
        if (session == null) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "会话不存在或已删除");
        }
        if (StringUtils.isNotBlank(session.getUserId()) && !userId.equals(session.getUserId())) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "无权操作该会话");
        }
        List<AiChatTurnRecord> turns = aiChatTurnRepository.listBySessionId(sessionId);
        int targetIndex = -1;
        AiChatTurnRecord target = null;
        AiChatTurnRecord nextTurn = null;
        // 使用 ListIterator 一次顺序扫描：既定位目标轮次，也顺手记录下一轮，
        // 避免 LinkedList 下按索引访问（get(i) / get(targetIndex + 1)）产生额外遍历
        ListIterator<AiChatTurnRecord> iterator = turns.listIterator();
        while (iterator.hasNext()) {
            int currentIndex = iterator.nextIndex();
            AiChatTurnRecord turn = iterator.next();
            if (turnId.equals(turn.getId())) {
                target = turn;
                targetIndex = currentIndex;
                if (iterator.hasNext()) {
                    nextTurn = iterator.next();
                }
                break;
            }
        }
        if (targetIndex < 0) {
            throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "轮次不存在或已回滚，请刷新会话");
        }

        int keepUpToSeq;
        String restoreStateJson;
        List<String> deleteTurnIds;
        if (mode == ChatRewindMode.EDIT || mode == ChatRewindMode.REGENERATE) {
            if (target.getUserSeq() == null) {
                throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "该轮次缺少用户消息事件，无法编辑或重新生成");
            }
            keepUpToSeq = target.getUserSeq() - 1;
            restoreStateJson = StringUtils.isBlank(target.getStateBeforeJson()) ? "{}" : target.getStateBeforeJson();
            deleteTurnIds = collectTurnIdsFrom(turns, targetIndex);
        } else {
            if (target.getLastSeq() == null) {
                throw new AppException(ResponseCode.ILLEGAL_PARAMETER, "该轮次缺少事件范围，无法回滚到此");
            }
            keepUpToSeq = target.getLastSeq();
            restoreStateJson = StringUtils.isBlank(session.getStateJson()) ? "{}" : session.getStateJson();
            if (nextTurn != null) {
                // 下一轮开始前的 state 快照 == 目标轮结束时的 state
                if (StringUtils.isNotBlank(nextTurn.getStateBeforeJson())) {
                    restoreStateJson = nextTurn.getStateBeforeJson();
                }
                deleteTurnIds = collectTurnIdsFrom(turns, targetIndex + 1);
            } else {
                deleteTurnIds = new ArrayList<>();
            }
        }

        AiChatRewindResult result;
        try {
            result = aiChatSessionRepository.rewind(sessionId, keepUpToSeq, restoreStateJson,
                    session.getVersion(), deleteTurnIds);
        } catch (IllegalStateException e) {
            // 版本冲突：通常是并发生成/另一路回滚刚好改了会话，提示用户刷新重试
            log.warn("会话回滚版本冲突 sessionId={} turnId={} mode={} error={}", sessionId, turnId, mode, e.getMessage());
            throw new AppException(ResponseCode.SESSION_BUSY, "会话状态已变化，请刷新后重试");
        }
        result.setUserText(target.getUserText());
        // 编辑/重新生成首轮会删光所有轮次：若当前标题仍是首轮自动生成的标题，则清空标题，
        // 下次发送消息时 startTurn 的 fillTitleIfBlank 会按新的首条用户消息重新生成；
        // 用户手动重命名过的标题不等于自动标题，保持不动，避免覆盖用户自定义名称。
        if ((mode == ChatRewindMode.EDIT || mode == ChatRewindMode.REGENERATE)
                && targetIndex == 0
                && StringUtils.isNotBlank(session.getTitle())
                && session.getTitle().equals(buildSessionTitle(target.getUserText()))) {
            try {
                aiChatSessionRepository.clearTitleIfMatches(sessionId, session.getTitle());
            } catch (Exception e) {
                log.warn("回滚后重置自动标题失败 sessionId={} error={}", sessionId, e.getMessage());
            }
        }
        log.info("会话回滚完成 sessionId={} turnId={} mode={} removedEvents={} removedTurns={}",
                sessionId, turnId, mode, result.getRemovedEventCount(), result.getRemovedTurnCount());
        if (restoreFiles) {
            try {
                AiChatFileRestoreResult fileRestore = toolFileBackupService.restoreForRemovedTurns(sessionId, deleteTurnIds);
                result.setFileRestore(fileRestore);
                log.info("会话回滚文件恢复完成 sessionId={} turnId={} restored={} deleted={} skipped={} failed={}",
                        sessionId, turnId,
                        fileRestore == null ? null : fileRestore.getRestoredCount(),
                        fileRestore == null ? null : fileRestore.getDeletedCount(),
                        fileRestore == null ? null : fileRestore.getSkippedCount(),
                        fileRestore == null ? null : fileRestore.getFailedCount());
            } catch (Exception e) {
                // 对话层已经回滚成功：文件恢复异常记录到结果，不反向破坏已提交的会话回滚
                log.error("会话回滚后恢复文件失败 sessionId={} turnId={}", sessionId, turnId, e);
                result.setFileRestore(AiChatFileRestoreResult.error("恢复文件失败：" + e.getMessage()));
            }
        }
        return result;
    }

    /**
     * 顺序收集 turns 从 fromIndex（含）到末尾的所有轮次 id。
     *
     * <p>使用 subList 视图 + 顺序迭代器，避免在 LinkedList 上写 for (i...) turns.get(i) 时退化为 O(n²)；
     * 创建结果列表时按尾部轮次数量预分配容量，避免 ArrayList 多次扩容。
     *
     * @param turns     轮次列表（可能是 ArrayList 或 LinkedList）
     * @param fromIndex 起始下标（含）
     * @return 从 fromIndex 到末尾的轮次 id 列表；fromIndex 越界时返回空列表
     */
    private static List<String> collectTurnIdsFrom(List<AiChatTurnRecord> turns, int fromIndex) {
        if (fromIndex >= turns.size()) {
            return new ArrayList<>();
        }
        List<AiChatTurnRecord> tail = turns.subList(fromIndex, turns.size());
        List<String> turnIds = new ArrayList<>(tail.size());
        for (AiChatTurnRecord turn : tail) {
            turnIds.add(turn.getId());
        }
        return turnIds;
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
            // 1. 会话级互斥：同一会话同时只允许一轮生成（并发请求直接以 SESSION_BUSY 错误返回）
            if (activeSessions.putIfAbsent(sessionId, Boolean.TRUE) != null) {
                return Flowable.error(new AppException(ResponseCode.SESSION_BUSY));
            }
            // 2. 回合开始：校验会话归属并插入 streaming 状态的 turn 投影（此时还没有任何 event）
            TurnContext turn;
            try {
                turn = startTurn(sessionId, userId, userText);
            } catch (RuntimeException e) {
                // 回合未建立（会话不存在/无权/写库失败）：释放锁，把异常交给下游错误处理
                activeSessions.remove(sessionId);
                return Flowable.error(e);
            }
            // 3. 调 Runner：把 turnId 通过 stateDelta 写入本次运行上下文，供写工具备份拦截器识别轮次；
            //    ADK 内部边产生 Event 边写 ai_chat_event；下游 doOnNext 同步喂给内存收集器
            Flowable<Event> stream;
            try {
                stream = runner.runAsync(userId, sessionId, content, runConfig,
                        Map.of(ToolBackupContextKeys.STATE_TURN_ID, turn.turnId,
                                ToolBackupContextKeys.STATE_AGENT_ID, agentId));
            } catch (RuntimeException e) {
                finalizeTurn(turn, TURN_STATUS_FAILED, e.getMessage());
                return Flowable.error(e);
            }
            if (stream == null) {
                finalizeTurn(turn, TURN_STATUS_FAILED, "Runner 返回了空事件流");
                return Flowable.empty();
            }
            // 4. 流终结（完成/失败/取消三选一）时回填 turn 终态，并在 finalizeTurn 的 finally 中释放会话锁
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
        } finally {
            // 终态（成功/失败/取消）均已落库或记录日志，释放会话锁，允许下一轮生成或会话回滚
            activeSessions.remove(turn.sessionId);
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