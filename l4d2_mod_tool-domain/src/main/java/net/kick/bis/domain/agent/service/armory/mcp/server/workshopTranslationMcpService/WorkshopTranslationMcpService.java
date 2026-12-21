package net.kick.bis.domain.agent.service.armory.mcp.server.workshopTranslationMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IWorkshopTranslationService（按软件配置翻译工坊标题/描述）包装成 AI 可调用的 @Tool 方法。
 * 安全：可能向第三方翻译服务发起 HTTP 请求，描述限定仅在用户明确要求翻译时调用；失败由领域服务兜底不抛异常。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 workshopTranslationMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopTranslationMcpService.converter.WorkshopTranslationMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopTranslationMcpService.valobj.McpWorkshopTranslationResult;
import net.kick.bis.domain.workshop.model.valobj.WorkshopTranslationResult;
import net.kick.bis.domain.workshop.service.IWorkshopTranslationService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

/**
 * 工坊翻译本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "工坊翻译", summary = "翻译创意工坊中的 Mod 文本")
@Service
@RequiredArgsConstructor
public class WorkshopTranslationMcpService {

    private final IWorkshopTranslationService workshopTranslationService;

    /**
     * 翻译工坊文本。
     */
    @Tool(name = "translateWorkshopText",
            description = "按软件当前工坊翻译配置（开关、服务商、源语言、目标语言；可用 getConfig 查看）翻译一段工坊标题或描述文本，返回 translatedText（最终展示文本）、"
                    + "translated（是否实际产生译文）、provider、sourceLang、targetLang 与 error。"
                    + "text 为空白时返回空译文与 error；翻译开关未开启、未配置目标语言、源与目标语言相同或已是目标语言时不翻译（translated=false，成功同语言时 error=null）；"
                    + "调用第三方翻译服务失败时不抛异常，返回原文 translated=false 与中文 error。长文本会自动分片重试，结果有 6 小时进程内缓存。"
                    + "可能向第三方翻译服务发 HTTP 请求：仅在用户明确要求把某段工坊文本翻译成配置的目标语言时调用；普通中英互译需求可直接处理，不必调用本工具。")
    public McpWorkshopTranslationResult translateWorkshopText(
            @ToolParam(description = "待翻译的工坊文本（标题或描述，可为空白，空白会返回未翻译与 error 提示）")
            String text) {
        WorkshopTranslationResult result = workshopTranslationService.translate(text);
        McpWorkshopTranslationResult converted = WorkshopTranslationMcpConverter.toResult(result);
        log.info("[Tool] translateWorkshopText translated={}, provider={}, textLength={}, error={}",
                converted.isTranslated(), converted.getProvider(), text == null ? 0 : text.length(), converted.getError());
        return converted;
    }
}