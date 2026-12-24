package net.kick.bis.types.enums;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 枚举。
 * 职责：定义统一响应码及其默认提示文案，供异常与响应体使用。
 * 使用方：domain 的 ChatService / Skill / Mcp 服务（抛 AppException 时取码）、trigger 层各 Controller
 *        （多数只取了 UN_ERROR，其余错误码仍以 "0001"~"0003" 字面量硬编码）。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 统一响应状态码枚举，包含编码与提示信息，
 * 作为接口返回体中的状态标识使用。
 */
@AllArgsConstructor
@NoArgsConstructor
@Getter
public enum ResponseCode {

    /** 成功，对应 Response.success/empty 中硬编码的 "0000" */
    SUCCESS("0000", "成功"),
    /** 未知失败 */
    UN_ERROR("0001", "未知失败"),
    /** 非法参数 */
    ILLEGAL_PARAMETER("0002", "非法参数"),
    /** 不存在的方法（如 Skill/MCP 工厂无匹配实现） */
    NOT_FOUND_METHOD("0003", "不存在的方法"),
    /** 未找到当前智能体 ID 所对应的智能体（枚举名含数字 0 拼写，历史遗留） */
    NOT_F0UND_AGENT("0004","未找到当前智能体ID所对应的智能体"),
    /** 参数为空 */
    PARAM_IS_NULL("0005","参数为空"),
    /** 未配置 addons 目录（与 UN_ERROR 区分，前端可据此引导用户去设置页） */
    ADDON_DIR_NOT_CONFIGURED("0006","未配置 addons 目录"),
    /** 本地读写或上游请求失败 */
    IO_ERROR("0007","读写或上游请求失败"),
    /** 会话正在生成回答（同一会话同时只允许一轮生成/回滚） */
    SESSION_BUSY("0008","该会话正在生成中，请稍后再试"),
    ;

    /** 响应码字符串（如 "0000"） */
    private String code;
    /** 默认提示信息（中文）；需要自定义文案时使用 AppException(ResponseCode, String)，不要修改枚举本身 */
    private String info;

}
