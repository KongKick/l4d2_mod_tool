package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：返回工坊翻译结果；失败时 text 为原文、translated=false，前端据此保留原文。
 * 使用方：trigger 层 WorkshopController。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 工坊翻译结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkshopTranslateResponseDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 最终文本：成功为译文，失败为原文 */
    private String text;

    /** 是否真正产生了不同的译文 */
    private Boolean translated;

    /** 实际使用的服务商 */
    private String provider;

    /** 源语言配置值；自动检测时仍为 auto */
    private String sourceLang;

    /** 目标语言配置值 */
    private String targetLang;

    /** 失败原因；成功时为空 */
    private String error;
}
