package net.kick.bis.domain.agent.service.armory.mcp.server.modDetailMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IModDetailService（单个 Mod 详情）包装成 AI 可调用的 @Tool 方法。
 * 说明：preview() 返回原始图片字节，模型无法消费，故意不暴露为工具；详情只返回 previewAvailable 标记。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 modDetailMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.modDetailMcpService.converter.ModDetailMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.modDetailMcpService.valobj.McpModDetail;
import net.kick.bis.domain.agent.service.armory.mcp.server.support.AddonDirMcpSupport;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.mod.model.valobj.ModDetail;
import net.kick.bis.domain.mod.service.IModDetailService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.nio.file.Path;

/**
 * Mod 详情查询本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "Mod 详情", summary = "查看 Mod 的详细信息、章节任务与说明")
@Service
@RequiredArgsConstructor
public class ModDetailMcpService {

    private final IModDetailService modDetailService;
    private final IConfigStore configStore;

    /**
     * 查询单个 Mod 的详情。
     */
    @Tool(name = "getModDetail",
            description = "查询单个 Mod 的详情：在 listMods 摘要（标题、位置、启用状态、大小、标签、作者、版本、工坊 ID、解析错误）基础上，"
                    + "额外返回完整描述（最多 2000 字符，超出标记 descriptionTruncated）、VPK 格式版本与条目数、"
                    + "是否有预览图（不返回图片本身）、地图战役与章节列表（章节代码、名称、支持模式）、工坊/作者链接。"
                    + "只读；用户想了解某个 Mod 的详细介绍、包含哪几章地图、是否损坏时调用，fileName 取自 listMods。")
    public McpModDetail getModDetail(
            @ToolParam(description = "Mod 的 VPK 文件名（含 .vpk，仅文件名不带路径），取自 listMods 返回的 fileName")
            String fileName) {
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("fileName 不能为空");
        }
        Path addonDir = AddonDirMcpSupport.requireAddonsDir(configStore);
        String trimmed = fileName.trim();
        ModDetail detail = modDetailService.detail(addonDir.toString(), trimmed);
        log.info("[Tool] getModDetail fileName={}, vpkVersion={}, fileCount={}", trimmed,
                detail == null || detail.getMod() == null ? null : detail.getMod().getVpkVersion(),
                detail == null || detail.getMod() == null ? null : detail.getMod().getFileCount());
        return ModDetailMcpConverter.toMcpDetail(detail);
    }
}