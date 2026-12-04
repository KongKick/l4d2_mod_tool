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
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.io.IOException;

/**
 * 全局异常处理器：统一把接口层异常转换为 {@link Response}，Controller 内不再重复 try/catch。
 *
 * <p>错误码映射：
 * <ul>
 *     <li>{@link AppException}：透传其 code 与 info（业务自定义码）</li>
 *     <li>{@link IllegalStateException}：0002 非法参数（保持 ProblemScan/Snapshot 原有行为）</li>
 *     <li>{@link IllegalArgumentException}：0002 非法参数</li>
 *     <li>{@link IOException}：0007 读写或上游请求失败</li>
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

    @ExceptionHandler(IOException.class)
    public Response<Void> handleIOException(IOException e) {
        log.error("IO 异常", e);
        return Response.error(ResponseCode.IO_ERROR.getCode(), "操作失败：" + e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public Response<Void> handleException(Exception e) {
        log.error("未处理异常", e);
        return Response.error(ResponseCode.UN_ERROR.getCode(), e.getMessage());
    }
}
