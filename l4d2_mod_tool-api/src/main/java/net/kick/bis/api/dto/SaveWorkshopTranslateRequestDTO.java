package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：保存工坊翻译设置，对应 POST /api/v1/toolConfig/workshopTranslate。
 * 使用方：trigger 层 ToolConfigController。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 保存工坊翻译设置请求。
 *
 * <p>customApiKey 为空表示不修改已保存的 Key；接口不会把 Key 回传给前端。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveWorkshopTranslateRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 是否开启工坊详情自动翻译 */
    private Boolean enabled;

    /** 翻译服务商：microsoft / yandex / custom */
    private String provider;

    /** 源语言：auto 或语言值 */
    private String sourceLang;

    /** 目标语言：语言值，不能为 auto */
    private String targetLang;

    /** 自定义 AI 的 OpenAI 兼容 Base URL */
    private String customBaseUrl;

    /** 自定义 AI 的模型 ID */
    private String customModelId;

    /** 自定义 AI 的 API Key；为空表示保留原值 */
    private String customApiKey;
}
