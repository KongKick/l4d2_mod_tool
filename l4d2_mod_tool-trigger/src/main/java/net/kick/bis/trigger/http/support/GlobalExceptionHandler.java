package net.kick.bis.trigger.http.support;

/*
 * 文件职责：trigger 层统一异常处理，把各 Controller 抛出的异常转换为统一响应体 Response。
 * 所属层：trigger / 接口层支撑组件。
 * 数据流：Controller 方法抛异常 → @RestControllerAdvice 匹配处理器 → Response{code,info,data=null}。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.api.response.Response;
import net.kick.bis.types.enums.ResponseCode;
import net.kick.bis.types.exception.AppException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.io.IOException;

/**
 * 全局异常处理器：统一把接口层异常转换为 {@link Response}，Controller 内不再重复 try/catch。
 *
 * <p>错误码映射：
 * <ul>
 *     <li>{@link AppException}：透传其 code 与 info（业务自定义码）</li>
 *     <li>{@link IllegalStateException}：0002 非法参数（保持 ProblemScan/Snapshot 原有行为）</li>
 *     <li>{@link IllegalArgumentException}：0002 非法参数</li>
 *     <li>{@link IOException}：0007 读写或上游请求失败；SSE 长连接被客户端断开时只记 debug，不再写 JSON 响应</li>
 *     <li>{@link HttpMessageNotReadableException}：0002 非法参数（请求体无法反序列化，如未知枚举值）</li>
 *     <li>其他 {@link Exception}：0001 未知失败</li>
 * </ul>
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(AppException.class)
    public Response<Void> handleAppException(AppException e) {
        log.warn("业务异常: code={}, info={}", e.getCode(), e.getInfo());
        return Response.error(e.getCode(), e.getInfo());
    }

    @ExceptionHandler(IllegalStateException.class)
    public Response<Void> handleIllegalStateException(IllegalStateException e) {
        log.warn("状态异常: {}", e.getMessage());
        return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), e.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public Response<Void> handleIllegalArgumentException(IllegalArgumentException e) {
        log.warn("参数异常: {}", e.getMessage());
        return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), e.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Response<Void> handleHttpMessageNotReadableException(HttpMessageNotReadableException e) {
        log.warn("请求体解析失败: {}", e.getMessage());
        return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "请求参数格式错误");
    }

    /** 上传文件超过 Spring multipart 上限时给出可读提示，避免只看到 500/未知失败。 */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public Response<Void> handleMaxUploadSizeExceededException(MaxUploadSizeExceededException e) {
        log.warn("上传文件超过限制: {}", e.getMessage());
        return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(),
                "上传文件超过 256MB 限制，暂不支持替换");
    }

    /**
     * SSE 连接被客户端关闭后，容器会异步派发一次异常；此时响应已经是
     * text/event-stream，不能再按普通 JSON 接口写 Response，否则会二次抛出
     * HttpMessageNotWritableException，日志里就会出现成串的 ERROR。
     */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void handleAsyncRequestNotUsable(AsyncRequestNotUsableException e) {
        log.debug("异步响应连接已断开: {}", e.getMessage());
    }

    @ExceptionHandler(IOException.class)
    public Response<Void> handleIOException(IOException e, HttpServletRequest request,
                                            HttpServletResponse response) {
        if (isStreamingRequest(request, response)) {
            log.debug("流式响应连接已断开: {}", e.getMessage());
            return null;
        }
        log.error("IO 异常", e);
        return Response.error(ResponseCode.IO_ERROR.getCode(), "操作失败：" + e.getMessage());
    }

    /** 判断异常是否来自 SSE/流式响应：这类连接断开是正常现象，不应按接口错误处理 */
    private boolean isStreamingRequest(HttpServletRequest request, HttpServletResponse response) {
        String uri = request.getRequestURI();
        if (uri != null && (uri.endsWith("/stream") || uri.endsWith("/chatStream"))) {
            return true;
        }
        String accept = request.getHeader(HttpHeaders.ACCEPT);
        if (accept != null && accept.contains(MediaType.TEXT_EVENT_STREAM_VALUE)) {
            return true;
        }
        String contentType = response.getContentType();
        return contentType != null && contentType.contains(MediaType.TEXT_EVENT_STREAM_VALUE);
    }

    @ExceptionHandler(Exception.class)
    public Response<Void> handleException(Exception e) {
        log.error("未处理异常", e);
        return Response.error(ResponseCode.UN_ERROR.getCode(), e.getMessage());
    }
}
