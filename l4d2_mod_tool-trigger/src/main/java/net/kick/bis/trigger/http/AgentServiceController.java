package net.kick.bis.trigger.http;

/*
 * 文件职责：AI 智能体 HTTP 接口，提供智能体配置查询、会话创建、普通对话与 SSE 式流式对话。
 * 所属层：trigger / 接口层，实现 api 模块的 IAgentService 契约。
 * 关键依赖：领域层 IChatService（Spring 注入），底层对接 ADK/大模型会话。
 * 数据流：请求 DTO → IChatService（创建会话 / 处理消息 / 消息流）→ api.dto Response 或 ResponseBodyEmitter。
 * 注意：这是本模块中唯一与 L4D2 本地工具无关的接口，属于独立的智能体上下文。
 */

import com.google.adk.utils.CollectionUtils;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.api.IAgentService;
import net.kick.bis.api.dto.*;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.service.IChatService;
import net.kick.bis.trigger.http.converter.AgentServiceDtoConverter;
import net.kick.bis.types.common.Constants;
import net.kick.bis.types.common.StrConstants;
import net.kick.bis.types.enums.ResponseCode;
import net.kick.bis.types.exception.AppException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;

import java.util.List;
import java.util.Objects;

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
            List<AiAgentConfigTableVO.Agent> agents = chatService.queryAiAgentConfigList();
            if (CollectionUtils.isNullOrEmpty(agents)){
                return Response.empty();
            }
            List<AiAgentConfigResponseDTO> list = agents.stream().filter(Objects::nonNull)
                    .map(dtoConverter::toAgentConfigDTO)
                    .toList();
            return Response.success(list);
        }catch (AppException e){
            return Response.<List<AiAgentConfigResponseDTO>>builder()
                    .code(e.getCode())
                    .info(e.getInfo())
                    .build();
        } catch (Exception e){
            // TODO(重构): 这里只返回 UN_ERROR 错误码、未记录异常日志（createSession/chat 同样如此），线上排查会丢失堆栈；建议至少 log.error 保留原因，再决定是否对外暴露。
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
    @PostMapping("/chatStream")
    public ResponseBodyEmitter chatStream(@RequestBody ChatRequestDTO requestDTO) {
        ResponseBodyEmitter emitter = new ResponseBodyEmitter(3 * 60 * 1000L);
        try {
            log.info("流式对话 agentId:{} userId:{} sessionId:{} message:{}", requestDTO.getAgentId(), requestDTO.getUserId(), requestDTO.getSessionId(), requestDTO.getMessage());
            chatService.handleMessageStream(requestDTO.getAgentId(), requestDTO.getUserId(), requestDTO.getSessionId(), requestDTO.getMessage())
                    .subscribe(
                            event -> {
                                try {
                                    emitter.send(event.stringifyContent());
                                } catch (Exception e) {
                                    log.error("流式对话发送失败", e);
                                    emitter.completeWithError(e);
                                }
                            },
                            emitter::completeWithError,
                            emitter::complete
                    );
        } catch (Exception e) {
            log.error("流式对话失败", e);
            emitter.completeWithError(e);
        }
        return emitter;
    }
}
