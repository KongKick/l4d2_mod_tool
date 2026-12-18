package net.kick.bis.domain.agent.service.armory.mcp.server.workshopTranslationMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：单次工坊文本翻译结果，包含最终展示文本、是否实际翻译、服务商/语言配置与错误信息。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 工坊文本翻译结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpWorkshopTranslationResult {

    /** 最终展示文本：成功为译文，失败或未翻译时为原文 */
    private String translatedText;
    /** 是否真正产生了译文；false 表示保留原文（未开启/已是目标语言/失败） */
    private boolean translated;
    /** 实际使用的翻译服务商配置值 */
    private String provider;
    /** 源语言配置值；自动检测时仍为 auto */
    private String sourceLang;
    /** 目标语言配置值 */
    private String targetLang;
    /** 失败或未翻译原因；成功时为 null */
    private String error;
}