package net.kick.bis.types.enums;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 枚举。
 * 职责：定义「检查更新」这一动作的结果状态，供 domain 的 UpdateService 与 trigger 层 DTO 转换共用。
 * 使用方：domain.update 的 UpdateCheckResult、trigger.http.converter 的 UpdateDtoConverter。
 */

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 版本检查状态。
 *
 * <p>前端契约值固定为小写字符串：pending（后端线程仍在请求 GitHub）、ok（已拿到最新版本号）、
 * error（网络不可达、超时或接口异常）。
 */
@Getter
@AllArgsConstructor
public enum UpdateCheckStateEnum {

    /** 后端启动后已发起检查，但还没有结果 */
    PENDING("pending", "待检查"),
    /** 已成功拿到 GitHub 最新 Release 的版本号 */
    OK("ok", "检查完成"),
    /** 请求超时、GitHub 不可达或返回数据异常 */
    ERROR("error", "检查失败");

    /** 前端契约值 */
    private final String value;

    /** 展示名称 */
    private final String desc;

    /** Jackson 序列化输出 value 而不是枚举常量名 */
    @JsonValue
    public String getValue() {
        return value;
    }
}
