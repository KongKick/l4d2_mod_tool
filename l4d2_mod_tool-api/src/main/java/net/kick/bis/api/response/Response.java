package net.kick.bis.api.response;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 统一响应体。
 * 职责：定义所有 HTTP 接口共用的返回结构（状态码 + 提示信息 + 业务数据），并提供成功/空数据/失败三个静态构造入口。
 * 使用方：trigger 层全部 Controller（ModController、WorkshopController、SnapshotController 等）直接返回本类型；
 *         api 层的 IAgentService 也以本类型作为返回契约。
 * 结构问题：code 用 String 而非 ResponseCode 枚举，且各 Controller 直接写 "0000"/"0001"/"0002"/"0003" 字面量，
 *         与 ResponseCode 枚举并存，状态码语义分散、无法集中维护。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 统一响应体，包含状态码、提示信息与业务数据，所有接口均以此结构返回。
 * <p>
 * JSON 形态：{"code":"0000","info":"获取数据成功","data":...}；前端以 code 判断成败（"0000" 为成功）。
 *
 * @param <T> 业务数据类型
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Response<T> implements Serializable {

    private static final long serialVersionUID = 7000723935764546321L;

    /**
     * 状态码：String 字符串，而非 int。
     * "0000" 表示成功（见 {@link net.kick.bis.types.enums.ResponseCode#SUCCESS}）；
     * 业务码统一取自 {@link ResponseCode}：0002 = 参数非法，0006 = 未配置 addons 目录，0007 = 读写/上游失败，
     * 0001 = 未知失败。不可空（成功响应必有值）。
     */
    private String code;

    /**
     * 提示信息（中文），直接展示给前端用户；失败时为错误原因，成功时为“获取数据成功”“数据为空”等固定文案。
     * 不可空。
     */
    private String info;

    /**
     * 业务数据载荷，类型由泛型 T 决定；失败或空数据时为 null。
     */
    private T data;

    /**
     * 构造“数据为空”的成功响应：code="0000"、info="数据为空"、data=null。
     * 注意：与 {@link #success(Object)} 的 code 相同，前端无法区分“成功但无数据”和“成功有数据”。
     *
     * @param <T> 业务数据类型
     * @return 空数据响应
     */
    public static <T> Response<T> empty(){
        Response<T> response = new Response<T>();
        response.code = "0000";
        response.info = "数据为空";
        response.data = null;
        return response;
    }

    /**
     * 构造成功响应：code="0000"、info="获取数据成功"、data 为传入数据。
     *
     * @param data 业务数据
     * @param <T>  业务数据类型
     * @return 成功响应
     */
    public static <T> Response<T> success(T data){
        Response<T> response = new Response<T>();
        response.code = "0000";
        response.info = "获取数据成功";
        response.data = data;
        return response;
    }

    /**
     * 构造失败响应：data 恒为 null。
     *
     * @param code    错误码（由调用方决定，通常取自 ResponseCode 或 Controller 内的字面量）
     * @param errInfo 错误提示信息，直接返回给前端展示
     * @param <T>     业务数据类型
     * @return 失败响应
     */
    public static <T> Response<T> error(String code,String errInfo) {
        Response<T> response = new Response<T>();
        response.code = code;
        response.info = errInfo;
        return response;
    }
}
