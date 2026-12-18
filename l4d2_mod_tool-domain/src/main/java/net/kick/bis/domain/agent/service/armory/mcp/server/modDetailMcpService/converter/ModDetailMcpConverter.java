package net.kick.bis.domain.agent.service.armory.mcp.server.modDetailMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：ModDetail 转为精简 MCP 视图：复用 ModMcpConverter，描述超 2000 字符截断，不携带预览图 data URL。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.modDetailMcpService.valobj.McpMissionChapter;
import net.kick.bis.domain.agent.service.armory.mcp.server.modDetailMcpService.valobj.McpModDetail;
import net.kick.bis.domain.agent.service.armory.mcp.server.modMcpSerivce.converter.ModMcpConverter;
import net.kick.bis.domain.mod.model.entity.ModEntity;
import net.kick.bis.domain.mod.model.valobj.ModDetail;
import net.kick.bis.domain.vpk.model.valobj.MissionChapter;
import net.kick.bis.domain.vpk.model.valobj.VpkDetail;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Mod 详情 → MCP 返回对象。
 */
public final class ModDetailMcpConverter {

    /** 描述文本返回上限 */
    private static final int MAX_DESCRIPTION_CHARS = 2000;

    private ModDetailMcpConverter() {
    }

    public static McpModDetail toMcpDetail(ModDetail source) {
        if (source == null) {
            return McpModDetail.builder().build();
        }
        ModEntity mod = source.getMod();
        VpkDetail vpk = source.getVpk();

        String description = mod == null ? null : blankToNull(mod.getDescription());
        boolean descriptionTruncated = false;
        if (description != null && description.length() > MAX_DESCRIPTION_CHARS) {
            description = description.substring(0, MAX_DESCRIPTION_CHARS);
            descriptionTruncated = true;
        }

        List<McpMissionChapter> chapters = new ArrayList<>();
        if (vpk != null && vpk.getChapters() != null) {
            for (MissionChapter chapter : vpk.getChapters()) {
                if (chapter == null) {
                    continue;
                }
                List<String> modes = new ArrayList<>();
                if (chapter.getModes() != null) {
                    chapter.getModes().stream().filter(Objects::nonNull).forEach(modes::add);
                }
                chapters.add(McpMissionChapter.builder()
                        .code(chapter.getCode())
                        .title(chapter.getTitle())
                        .modes(modes)
                        .build());
            }
        }

        return McpModDetail.builder()
                .mod(ModMcpConverter.toMcpModEntity(mod))
                .description(description)
                .descriptionTruncated(descriptionTruncated)
                .vpkVersion(mod == null ? 0 : mod.getVpkVersion())
                .fileCount(mod == null ? -1 : mod.getFileCount())
                .previewAvailable(vpk != null && vpk.isPreviewAvailable())
                .campaign(vpk == null ? null : vpk.getCampaign())
                .chapters(chapters)
                .workshopUrl(vpk == null ? null : vpk.getWorkshopUrl())
                .build();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}