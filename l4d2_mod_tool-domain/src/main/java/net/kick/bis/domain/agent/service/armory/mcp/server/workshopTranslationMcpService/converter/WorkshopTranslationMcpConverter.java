package net.kick.bis.domain.agent.service.armory.mcp.server.workshopTranslationMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：把 WorkshopTranslationResult 转换为 MCP 返回 DTO。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.workshopTranslationMcpService.valobj.McpWorkshopTranslationResult;
import net.kick.bis.domain.workshop.model.valobj.WorkshopTranslationResult;

/**
 * 工坊翻译 MCP 转换器。
 */
public final class WorkshopTranslationMcpConverter {

    private WorkshopTranslationMcpConverter() {
    }

    /**
     * 领域翻译结果 → MCP 翻译结果。
     */
    public static McpWorkshopTranslationResult toResult(WorkshopTranslationResult source) {
        if (source == null) {
            return McpWorkshopTranslationResult.builder()
                    .translated(false)
                    .error("翻译服务未返回结果")
                    .build();
        }
        return McpWorkshopTranslationResult.builder()
                .translatedText(source.getText())
                .translated(source.isTranslated())
                .provider(source.getProvider())
                .sourceLang(source.getSourceLang())
                .targetLang(source.getTargetLang())
                .error(source.getError())
                .build();
    }
}