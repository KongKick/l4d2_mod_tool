package net.kick.bis.domain.agent.service.armory.mcp.server.tagIndexMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：TagEntry → McpModTag；未索引时返回空标签与 hidden=false。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.tagIndexMcpService.valobj.McpModTag;
import net.kick.bis.domain.tagIndexStore.model.valobj.TagEntry;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 标签索引 → MCP 返回对象。
 */
public final class TagIndexMcpConverter {

    private TagIndexMcpConverter() {
    }

    public static McpModTag toView(String fileName, TagEntry source) {
        if (source == null) {
            return McpModTag.builder()
                    .fileName(fileName)
                    .indexed(false)
                    .primaryTag("")
                    .secondaryTags(new ArrayList<>())
                    .hidden(false)
                    .build();
        }
        List<String> secondary = new ArrayList<>();
        if (source.getSecondaryTags() != null) {
            source.getSecondaryTags().stream().filter(Objects::nonNull).forEach(secondary::add);
        }
        return McpModTag.builder()
                .fileName(fileName)
                .indexed(true)
                .primaryTag(source.getPrimaryTag() == null ? "" : source.getPrimaryTag())
                .secondaryTags(secondary)
                .hidden(source.isHidden())
                .build();
    }
}