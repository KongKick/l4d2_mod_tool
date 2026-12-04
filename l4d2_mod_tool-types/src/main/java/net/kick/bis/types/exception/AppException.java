package net.kick.bis.types.exception;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 异常。
 * 职责：业务异常载体，携带错误码与提示信息，供各层在业务校验失败时抛出。
 * 使用方：domain 的 ChatService / SkillCreateService / McpCreateService 抛
 *        {@code new AppException(ResponseCode.XXX)}；trigger 层 AgentServiceController 捕获后转成 Response。
 * 说明：项目未配置 @RestControllerAdvice 全局异常处理，异常需由 Controller 各自 try-catch 转换。
 */

import lombok.Data;
import lombok.EqualsAndHashCode;
import net.kick.bis.types.enums.ResponseCode;

/**
 * 应用自定义运行时异常，携带业务异常码与提示信息，
 * 由各层在出现业务错误时抛出并由全局异常处理统一转换。
 */
@EqualsAndHashCode(callSuper = true)
@Data
public class AppException extends RuntimeException {

    private static final long serialVersionUID = 5317680961212299217L;

    /** 异常码 */
    private String code;

    /** 异常信息 */
    private String info;

    /**
     * 仅指定错误码，info 保持 null（调用方通常再用 AppException(ResponseCode, String) 或构造器补文案）。
     *
     * @param code 错误码
     */
    public AppException(String code) {
        this.code = code;
    }

    /**
     * 指定错误码与根因，info 保持 null。
     *
     * @param code  错误码
     * @param cause 根因异常
     */
    public AppException(String code, Throwable cause) {
        this.code = code;
        super.initCause(cause);
    }

    /**
     * 指定错误码与提示信息。
     *
     * @param code    错误码
     * @param message 提示信息（同时写入 info 字段）
     */
    public AppException(String code, String message) {
        this.code = code;
        this.info = message;
    }

    /**
     * 指定错误码、提示信息与根因。
     *
     * @param code    错误码
     * @param message 提示信息
     * @param cause   根因异常
     */
    public AppException(String code, String message, Throwable cause) {
        this.code = code;
        this.info = message;
        super.initCause(cause);
    }

    /**
     * 从响应码枚举构造，直接复制其 code 与 info。
     *
     * @param responseCode 响应码枚举
     */
    public AppException(ResponseCode responseCode){
        this.code = responseCode.getCode();
        this.info = responseCode.getInfo();
    }

    /**
     * 从响应码枚举构造，并使用调用方提供的自定义文案覆盖默认 info。
     * 枚举本身保持不变，避免修改全局单例。
     *
     * @param responseCode 响应码枚举
     * @param info         自定义提示信息
     */
    public AppException(ResponseCode responseCode, String info){
        this.code = responseCode.getCode();
        this.info = info;
    }

    // TODO(重构): AppException#toString 使用历史包名 net.kick.bis.x.api.types.exception.XApiException，与实际类名/包名不符，日志排查会误导，建议改为 getClass().getName()。

    @Override
    public String toString() {
        return "net.kick.bis.x.api.types.exception.XApiException{" +
                "code='" + code + '\'' +
                ", info='" + info + '\'' +
                '}';
    }

}
