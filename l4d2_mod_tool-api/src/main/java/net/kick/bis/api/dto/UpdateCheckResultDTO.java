package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载「读取版本检查结果」接口的响应数据，对应 GET /api/v1/update/check 的 Response.data。
 * 使用方：trigger 层 UpdateController#getCheckResult。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 版本检查结果响应。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateCheckResultDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 状态：pending 待检查 / ok 已拿到最新版本 / error 检查失败 */
    private String state;

    /** GitHub 最新 Release 的 tag（如 v0.2.0）；pending 或 error 时为 null */
    private String latestVersion;

    /** Release 页面地址；pending 或 error 时为 null */
    private String releaseUrl;

    /** 失败原因；成功时为 null */
    private String message;
}
