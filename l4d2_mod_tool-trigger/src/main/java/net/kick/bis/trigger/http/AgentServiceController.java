package net.kick.bis.trigger.http;

/*
 * 文件职责：AI 智能体 HTTP 接口，提供智能体配置查询、会话创建、普通对话与 SSE 式流式对话。
 * 所属层：trigger / 接口层，实现 api 模块的 IAgentService 契约。
 * 关键依赖：领域层 IChatService（Spring 注入），底层对接 ADK/大模型会话。
 * 数据流：请求 DTO → IChatService（创建会话 / 处理消息 / 消息流）→ api.dto Response 或 ResponseBodyEmitter。
 * 注意：这是本模块中唯一与 L4D2 本地工具无关的接口，属于独立的智能体上下文。
 */

import com.google.adk.events.Event;
import com.google.adk.utils.CollectionUtils;
import com.google.genai.types.Part;
import io.reactivex.rxjava3.disposables.Disposable;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.api.IAgentService;
import net.kick.bis.api.dto.*;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.agent.model.valobj.AiAgentRuntime;
import net.kick.bis.domain.agent.model.valobj.AiChatRewindResult;
import net.kick.bis.domain.agent.model.valobj.AiChatSessionRecord;
import net.kick.bis.domain.agent.model.valobj.AiChatTurnRecord;
import net.kick.bis.domain.agent.model.valobj.ChatRewindMode;
import net.kick.bis.domain.agent.service.IChatService;
import net.kick.bis.trigger.http.converter.AgentServiceDtoConverter;
import net.kick.bis.types.common.Constants;
import net.kick.bis.types.common.StrConstants;
import net.kick.bis.types.enums.ResponseCode;
import net.kick.bis.types.exception.AppException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * AI 智能体接口：查询智能体配置、创建会话、普通对话与流式对话。
 *
 * <p>生命周期：Spring 单例 Bean（@RestController）；流式接口每次请求新建一个 ResponseBodyEmitter。
 * 线程安全：本类无可变状态，会话在 IChatService 侧维护；流式回调可能在其他线程触发 emitter.send。
 *
 * <p>持有的可变状态：无。
 */
@Slf4j
@RestController
@RequestMapping("/api/v1")
public class AgentServiceController implements IAgentService {

    @Autowired
    private IChatService chatService;

    @Autowired
    private AgentServiceDtoConverter dtoConverter;

    /**
     * 查询智能体配置列表。
     *
     * @return 配置为空时返回空响应；AppException 透传其 code/info；其他异常统一返回 UN_ERROR
     * 异常：内部捕获，不向外抛出
     * 副作用：只读（依赖 IChatService 读取智能体配置）
     */
    @Override
    @GetMapping("/queryAiAgentConfigList")
    public Response<List<AiAgentConfigResponseDTO>> queryAiAgentConfigList() {
        try{
            List<AiAgentRuntime> agents = chatService.queryAiAgentConfigList();
            if (CollectionUtils.isNullOrEmpty(agents)){
                return Response.empty();
            }
            List<AiAgentConfigResponseDTO> list = agents.stream().filter(Objects::nonNull)
                    .map(dtoConverter::toAgentConfigDTO)
                    .filter(Objects::nonNull)
                    .toList();
            return Response.success(list);
        }catch (AppException e){
            return Response.<List<AiAgentConfigResponseDTO>>builder()
                    .code(e.getCode())
                    .info(e.getInfo())
                    .build();
        } catch (Exception e){
            log.error("查询智能体配置列表失败", e);
            return Response.<List<AiAgentConfigResponseDTO>>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .build();
        }

    }

    /**
     * 创建会话。
     *
     * @param requestDTO 请求体，userId / agentId 必填
     * @return 含 sessionId 的响应；参数为空返回 PARAM_IS_NULL；AppException 透传；其他异常返回 UN_ERROR
     * 异常：内部捕获，不向外抛出
     * 副作用：在智能体会话存储中新增一条会话（修改服务端状态）
     */
    @Override
    @PostMapping("/createSession")
    public Response<CreateSessionResponseDTO> createSession(@RequestBody CreateSessionRequestDTO requestDTO) {
        try{
            String userId = requestDTO.getUserId();
            String agentId = requestDTO.getAgentId();
            if (StringUtils.isBlank(userId)||StringUtils.isBlank(agentId)){
                return Response.error(ResponseCode.PARAM_IS_NULL.getCode(),ResponseCode.PARAM_IS_NULL.getInfo());
            }
            String sessionId = chatService.createSession(agentId, userId);
            return Response.success(dtoConverter.toCreateSessionResponseDTO(sessionId));
        } catch (AppException e) {
            return Response.<CreateSessionResponseDTO>builder()
                    .code(e.getCode())
                    .info(e.getInfo())
                    .build();
        }catch (Exception e) {
            log.error("创建会话失败 request={}", requestDTO, e);
            return Response.<CreateSessionResponseDTO>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .build();
        }

    }

    /**
     * 普通（非流式）对话：一次性返回拼接后的完整回复。
     *
     * @param requestDTO 请求体，userId / agentId / message 必填，sessionId 为空时自动创建会话
     * @return 回复内容（多段以换行拼接）；参数为空返回 0002；AppException 透传；其他异常返回 UN_ERROR
     * 异常：内部捕获，不向外抛出
     * 副作用：可能新增会话；会推进智能体对话上下文
     */
    @Override
    @PostMapping("/chat")
    public Response<ChatResponseDTO> chat(@RequestBody ChatRequestDTO requestDTO) {
        try {
            String agentId = requestDTO.getAgentId();
            String userId = requestDTO.getUserId();
            String message = requestDTO.getMessage();
            if (StringUtils.isBlank(userId)||StringUtils.isBlank(agentId)){
                return Response.error("0002","参数为空");
            }
            if (StringUtils.isBlank(message)){
                return Response.error("0002","消息内容为空");
            }
            String sessionId = requestDTO.getSessionId();
            if (StringUtils.isBlank(sessionId)){
                sessionId = chatService.createSession(agentId, userId);
            }
            List<String> result = chatService.handleMessage(agentId, userId, sessionId, message);
            if (CollectionUtils.isNullOrEmpty(result)){
                return Response.empty();
            }
            String join = String.join(StrConstants.NEWLINE, result);
            return Response.success(dtoConverter.toChatResponseDTO(join));
        }catch (AppException e){
            return Response.<ChatResponseDTO>builder()
                    .code(e.getCode())
                    .info(e.getInfo())
                    .build();
        }catch (Exception e){
            log.error("普通对话失败", e);
            return Response.<ChatResponseDTO>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .build();
        }
    }

    /**
     * 流式对话：把消息流逐个事件写入 ResponseBodyEmitter（超时 3 分钟）。
     *
     * @param requestDTO 请求体，agentId / userId / sessionId / message 直接透传给领域层，不做校验
     * @return 未完成的 ResponseBodyEmitter，由 Spring 异步写出；流结束或异常时 complete
     * 异常：订阅过程中的异常通过 completeWithError 回传客户端，不向方法外抛
     * 副作用：HTTP 长连接；订阅回调在领域层的线程上执行，会持续写响应体
     */
    @Override
    @PostMapping(value = "/chatStream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseBodyEmitter chatStream(@RequestBody ChatRequestDTO requestDTO) {
        ResponseBodyEmitter emitter = new ResponseBodyEmitter(3 * 60 * 1000L);
        // 每轮 LLM 输出内，已通过 partial 事件流式发给前端的思考/正文文本；
        // 流结束时的非 partial 聚合事件内容与其一致，不重复下发，只用于 ADK 落会话历史。
        final StringBuilder streamedText = new StringBuilder();
        final StringBuilder streamedThought = new StringBuilder();
        final AtomicReference<Disposable> subscriptionRef = new AtomicReference<>();
        try {
            log.info("流式对话 agentId:{} userId:{} sessionId:{} message:{}", requestDTO.getAgentId(), requestDTO.getUserId(), requestDTO.getSessionId(), requestDTO.getMessage());
            Disposable subscription = chatService.handleMessageStream(requestDTO.getAgentId(), requestDTO.getUserId(), requestDTO.getSessionId(), requestDTO.getMessage())
                    .subscribe(
                            event -> {
                                if (event == null) {
                                    return;
                                }
                                try {
                                    ExtractedText extracted = extractEventText(event);
                                    boolean partial = event.partial().orElse(false);
                                    if (partial) {
                                        // 流式增量：边生成边推送
                                        if (!extracted.thought().isEmpty()) {
                                            streamedThought.append(extracted.thought());
                                            sendStreamEvent(emitter, "thinking", extracted.thought());
                                        }
                                        if (!extracted.text().isEmpty()) {
                                            streamedText.append(extracted.text());
                                            sendStreamEvent(emitter, "content", extracted.text());
                                        }
                                    } else {
                                        // 非 partial：非流式单条响应，或流式结束时的聚合响应
                                        if (!extracted.thought().isEmpty()) {
                                            String delta = consumeFinalDelta(streamedThought, extracted.thought());
                                            if (!delta.isEmpty()) {
                                                sendStreamEvent(emitter, "thinking", delta);
                                            }
                                        }
                                        if (!extracted.text().isEmpty()) {
                                            String delta = consumeFinalDelta(streamedText, extracted.text());
                                            if (!delta.isEmpty()) {
                                                sendStreamEvent(emitter, "content", delta);
                                            }
                                        }
                                        // 一轮模型输出结束（含工具调用前的输出），清空已发送缓存，下一轮重新累计
                                        streamedThought.setLength(0);
                                        streamedText.setLength(0);
                                    }
                                } catch (IOException e) {
                                    log.debug("流式对话客户端已断开: {}", e.getMessage());
                                    emitter.completeWithError(e);
                                } catch (Exception e) {
                                    log.error("流式对话事件处理失败", e);
                                    emitter.completeWithError(e);
                                }
                            },
                            error -> {
                                log.error("流式对话失败", error);
                                sendErrorAndComplete(emitter, error);
                            },
                            () -> {
                                try {
                                    sendStreamEvent(emitter, "done", null);
                                    emitter.complete();
                                } catch (Exception e) {
                                    log.debug("流式对话结束发送失败（连接可能已断开）: {}", e.getMessage());
                                    emitter.completeWithError(e);
                                }
                            }
                    );
            subscriptionRef.set(subscription);
            // 客户端断开、超时或完成时取消上游订阅，停止继续消耗模型
            emitter.onCompletion(() -> disposeQuietly(subscriptionRef.get()));
            emitter.onTimeout(() -> {
                disposeQuietly(subscriptionRef.get());
                emitter.complete();
            });
        } catch (Exception e) {
            log.error("流式对话失败", e);
            sendErrorAndComplete(emitter, e);
        }
        return emitter;
    }

    /**
     * 查询历史会话列表（只含已有消息的会话，按最后消息时间倒序）。
     *
     * @param requestDTO agentId / userId 必填
     * @return 会话摘要列表；参数为空返回 PARAM_IS_NULL；AppException 透传；其他异常返回 UN_ERROR
     * 异常：内部捕获，不向外抛出
     * 副作用：只读 ai_chat_session 表
     */
    @Override
    @PostMapping("/listChatSessions")
    public Response<List<ChatSessionSummaryDTO>> listChatSessions(@RequestBody ListChatSessionsRequestDTO requestDTO) {
        try {
            if (requestDTO == null || StringUtils.isBlank(requestDTO.getAgentId()) || StringUtils.isBlank(requestDTO.getUserId())) {
                return Response.error(ResponseCode.PARAM_IS_NULL.getCode(), ResponseCode.PARAM_IS_NULL.getInfo());
            }
            List<AiChatSessionRecord> sessions = chatService.listSessions(requestDTO.getAgentId(), requestDTO.getUserId());
            List<ChatSessionSummaryDTO> list = sessions.stream()
                    .filter(Objects::nonNull)
                    .map(dtoConverter::toChatSessionSummaryDTO)
                    .filter(Objects::nonNull)
                    .toList();
            return Response.success(list);
        } catch (AppException e) {
            return Response.<List<ChatSessionSummaryDTO>>builder()
                    .code(e.getCode())
                    .info(e.getInfo())
                    .build();
        } catch (Exception e) {
            log.error("查询会话列表失败", e);
            return Response.<List<ChatSessionSummaryDTO>>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .build();
        }
    }

    /**
     * 查询某会话的全部对话轮次（用于切换历史会话时回填消息）。
     *
     * @param requestDTO sessionId / userId 必填
     * @return 轮次列表（按时间升序）；参数为空返回 PARAM_IS_NULL；会话不存在/无权等 AppException 透传；其他异常返回 UN_ERROR
     * 异常：内部捕获，不向外抛出
     * 副作用：只读 ai_chat_session / ai_chat_turn 表
     */
    @Override
    @PostMapping("/listSessionTurns")
    public Response<List<ChatTurnDTO>> listSessionTurns(@RequestBody ChatSessionIdRequestDTO requestDTO) {
        try {
            if (requestDTO == null
                    || StringUtils.isBlank(requestDTO.getSessionId())
                    || StringUtils.isBlank(requestDTO.getUserId())) {
                return Response.error(ResponseCode.PARAM_IS_NULL.getCode(), ResponseCode.PARAM_IS_NULL.getInfo());
            }
            List<AiChatTurnRecord> turns = chatService.listTurns(requestDTO.getSessionId(), requestDTO.getUserId());
            List<ChatTurnDTO> list = turns.stream()
                    .filter(Objects::nonNull)
                    .map(dtoConverter::toChatTurnDTO)
                    .filter(Objects::nonNull)
                    .toList();
            return Response.success(list);
        } catch (AppException e) {
            return Response.<List<ChatTurnDTO>>builder()
                    .code(e.getCode())
                    .info(e.getInfo())
                    .build();
        } catch (Exception e) {
            log.error("查询会话轮次失败", e);
            return Response.<List<ChatTurnDTO>>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .build();
        }
    }

    /**
     * 重命名会话标题。
     *
     * @param requestDTO sessionId / title 必填
     * @return true 表示成功；参数为空返回 PARAM_IS_NULL；会话不存在等 AppException 透传；其他异常返回 UN_ERROR
     * 异常：内部捕获，不向外抛出
     * 副作用：更新 ai_chat_session.title
     */
    @Override
    @PostMapping("/renameChatSession")
    public Response<Boolean> renameChatSession(@RequestBody RenameChatSessionRequestDTO requestDTO) {
        try {
            if (requestDTO == null || StringUtils.isBlank(requestDTO.getSessionId()) || StringUtils.isBlank(requestDTO.getTitle())) {
                return Response.error(ResponseCode.PARAM_IS_NULL.getCode(), ResponseCode.PARAM_IS_NULL.getInfo());
            }
            chatService.renameSession(requestDTO.getSessionId(), requestDTO.getTitle());
            return Response.success(true);
        } catch (AppException e) {
            return Response.<Boolean>builder()
                    .code(e.getCode())
                    .info(e.getInfo())
                    .build();
        } catch (Exception e) {
            log.error("重命名会话失败", e);
            return Response.<Boolean>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .build();
        }
    }

    /**
     * 逻辑删除会话（带 userId 归属校验）。
     *
     * @param requestDTO sessionId / userId 必填
     * @return true 表示成功；参数为空返回 PARAM_IS_NULL；会话不存在或无权操作等 AppException 透传；其他异常返回 UN_ERROR
     * 异常：内部捕获，不向外抛出
     * 副作用：逻辑删除 ai_chat_session 一行
     */
    @Override
    @PostMapping("/deleteChatSession")
    public Response<Boolean> deleteChatSession(@RequestBody DeleteChatSessionRequestDTO requestDTO) {
        try {
            if (requestDTO == null || StringUtils.isBlank(requestDTO.getSessionId()) || StringUtils.isBlank(requestDTO.getUserId())) {
                return Response.error(ResponseCode.PARAM_IS_NULL.getCode(), ResponseCode.PARAM_IS_NULL.getInfo());
            }
            chatService.deleteSession(requestDTO.getSessionId(), requestDTO.getUserId());
            return Response.success(true);
        } catch (AppException e) {
            return Response.<Boolean>builder()
                    .code(e.getCode())
                    .info(e.getInfo())
                    .build();
        } catch (Exception e) {
            log.error("删除会话失败", e);
            return Response.<Boolean>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .build();
        }
    }

    /**
     * 回滚会话到指定轮次：edit（编辑重发）/ regenerate（重新生成）/ rollbackTo（回滚到此）。
     *
     * <p>默认只回滚对话层（事件、轮次、session.state）；当 restoreFiles=true 时，
     * 还会按写前快照恢复被删除轮次中 AI 写工具修改过的文件、删除 AI 新建的文件，冲突项跳过并返回明细。
     *
     * @param requestDTO sessionId / userId / turnId / mode 必填，restoreFiles 可选（默认 false）
     * @return 回滚结果（删除事件数、轮次数、目标轮用户提问文本）；
     *         参数为空返回 PARAM_IS_NULL；会话忙/不存在等 AppException 透传；其他异常返回 UN_ERROR
     * 异常：内部捕获，不向外抛出
     * 副作用：删事件、逻辑删轮次、回退会话状态（同一事务）
     */
    @Override
    @PostMapping("/rewindChatSession")
    public Response<RewindChatSessionResponseDTO> rewindChatSession(@RequestBody RewindChatSessionRequestDTO requestDTO) {
        try {
            if (requestDTO == null
                    || StringUtils.isBlank(requestDTO.getSessionId())
                    || StringUtils.isBlank(requestDTO.getUserId())
                    || StringUtils.isBlank(requestDTO.getTurnId())
                    || StringUtils.isBlank(requestDTO.getMode())) {
                return Response.error(ResponseCode.PARAM_IS_NULL.getCode(), ResponseCode.PARAM_IS_NULL.getInfo());
            }
            ChatRewindMode mode = ChatRewindMode.fromCode(requestDTO.getMode());
            if (mode == null) {
                return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "不支持的回滚模式：" + requestDTO.getMode());
            }
            AiChatRewindResult result = chatService.rewindTurn(
                    requestDTO.getSessionId(), requestDTO.getUserId(), requestDTO.getTurnId(), mode,
                    Boolean.TRUE.equals(requestDTO.getRestoreFiles()));
            return Response.success(dtoConverter.toRewindChatSessionResponseDTO(requestDTO.getSessionId(), result));
        } catch (AppException e) {
            return Response.<RewindChatSessionResponseDTO>builder()
                    .code(e.getCode())
                    .info(e.getInfo())
                    .build();
        } catch (Exception e) {
            log.error("回滚会话失败", e);
            return Response.<RewindChatSessionResponseDTO>builder()
                    .code(ResponseCode.UN_ERROR.getCode())
                    .info(ResponseCode.UN_ERROR.getInfo())
                    .build();
        }
    }

    /**
     * 从 ADK 事件中拆分思考文本与正式回答文本（忽略工具调用/工具响应等非文本 Part）。
     */
    private static ExtractedText extractEventText(Event event) {
        if (event == null || event.content().isEmpty()) {
            return new ExtractedText("", "");
        }
        StringBuilder thought = new StringBuilder();
        StringBuilder text = new StringBuilder();
        for (Part part : event.content().get().parts().orElse(Collections.emptyList())) {
            if (part.text().isEmpty() || part.text().get().isEmpty()) {
                continue;
            }
            if (part.thought().orElse(false)) {
                thought.append(part.text().get());
            } else {
                text.append(part.text().get());
            }
        }
        return new ExtractedText(thought.toString(), text.toString());
    }

    /**
     * 计算非 partial 最终文本相对已流式发送内容的增量：
     * 流式聚合结果等于已发送内容时返回空串；没有流式增量（非流式单条响应）时返回全文。
     */
    private static String consumeFinalDelta(StringBuilder streamed, String full) {
        if (full == null || full.isEmpty()) {
            return "";
        }
        if (streamed.length() == 0) {
            return full;
        }
        String sent = streamed.toString();
        if (full.equals(sent)) {
            return "";
        }
        if (full.startsWith(sent)) {
            return full.substring(sent.length());
        }
        // 极端情况下聚合文本与前序分片不一致：宁可不发也不要把整段回答重复显示一遍
        log.debug("流式最终文本与前序增量不一致，跳过重复输出");
        return "";
    }

    /**
     * 发送一条 SSE 数据帧：data: {"type":"thinking|content|done","delta":"..."}\n\n
     */
    private static void sendStreamEvent(ResponseBodyEmitter emitter, String type, String delta) throws IOException {
        String payload;
        if ("done".equals(type)) {
            payload = "{\"type\":\"done\"}";
        } else {
            payload = "{\"type\":\"" + type + "\",\"delta\":\"" + escapeJson(delta == null ? "" : delta) + "\"}";
        }
        byte[] bytes = ("data: " + payload + "\n\n").getBytes(StandardCharsets.UTF_8);
        emitter.send(bytes, new MediaType("text", "event-stream", StandardCharsets.UTF_8));
    }

    /**
     * 发送错误帧并结束响应：前端收到后按普通异常展示请求失败原因。
     */
    private static void sendErrorAndComplete(ResponseBodyEmitter emitter, Throwable error) {
        // AppException 的提示文案在 info 字段（不写入 Throwable.message），优先取它，前端才能看到“会话不存在或已删除”这类具体原因
        String message;
        if (error instanceof AppException appException && StringUtils.isNotBlank(appException.getInfo())) {
            message = appException.getInfo();
        } else if (error == null || StringUtils.isBlank(error.getMessage())) {
            message = "对话失败";
        } else {
            message = error.getMessage();
        }
        try {
            String payload = "{\"type\":\"error\",\"message\":\"" + escapeJson(message) + "\"}";
            byte[] bytes = ("data: " + payload + "\n\n").getBytes(StandardCharsets.UTF_8);
            emitter.send(bytes, new MediaType("text", "event-stream", StandardCharsets.UTF_8));
            emitter.complete();
        } catch (Exception sendError) {
            log.debug("发送流式错误帧失败（连接可能已断开）: {}", sendError.getMessage());
            emitter.completeWithError(error == null ? sendError : error);
        }
    }

    private static void disposeQuietly(Disposable disposable) {
        if (disposable != null && !disposable.isDisposed()) {
            disposable.dispose();
        }
    }

    /**
     * JSON 字符串转义（仅处理控制字符与引号/反斜杠，中文按 UTF-8 原样输出）。
     */
    private static String escapeJson(String value) {
        StringBuilder sb = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }

    /** 单个 ADK 事件拆分出的思考文本与正式回答文本 */
    private record ExtractedText(String thought, String text) {
    }
}
