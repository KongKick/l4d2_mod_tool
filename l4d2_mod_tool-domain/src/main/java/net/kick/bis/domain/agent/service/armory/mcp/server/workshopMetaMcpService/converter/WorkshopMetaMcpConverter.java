package net.kick.bis.domain.agent.service.armory.mcp.server.workshopMetaMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：把 WorkshopMeta 与开关/更新判断结果转换为 MCP 只读诊断 DTO，描述截断到固定长度。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.workshopMetaMcpService.valobj.McpWorkshopMeta;
import net.kick.bis.domain.workshop.model.valobj.WorkshopMeta;

import java.nio.file.Path;

/**
 * 工坊 .meta 诊断 MCP 转换器。
 */
public final class WorkshopMetaMcpConverter {

    /** .meta 描述最多返回的字符数 */
    private static final int MAX_DESC = 1000;

    private WorkshopMetaMcpConverter() {
    }

    /**
     * 组合 .meta 内容、开关状态与更新判断为诊断视图。
     *
     * @param vpkPath            VPK 路径
     * @param meta               读取到的 .meta；不存在或无法解析时为 null
     * @param metaEnabled        工坊信息存储开关
     * @param updateCheckEnabled 更新检测开关
     * @param updateAvailable    远端时间是否晚于本地下载时间（meta 为空时应为 false）
     */
    public static McpWorkshopMeta toView(Path vpkPath, WorkshopMeta meta, boolean metaEnabled,
                                         boolean updateCheckEnabled, boolean updateAvailable) {
        McpWorkshopMeta.McpWorkshopMetaBuilder builder = McpWorkshopMeta.builder()
                .vpkPath(vpkPath == null ? null : vpkPath.toString())
                .metaPresent(meta != null)
                .metaEnabled(metaEnabled)
                .updateCheckEnabled(updateCheckEnabled)
                .updateAvailable(meta != null && updateAvailable);
        if (meta == null) {
            return builder.build();
        }
        String rawDesc = meta.getDescription();
        boolean truncated = rawDesc != null && rawDesc.length() > MAX_DESC;
        return builder
                .workshopId(meta.getWorkshopId())
                .title(meta.getTitle())
                .author(meta.getAuthor())
                .description(!truncated ? rawDesc : rawDesc.substring(0, MAX_DESC) + "…")
                .descriptionTruncated(truncated)
                .previewUrl(meta.getPreviewUrl())
                .fileUrl(meta.getFileUrl())
                .downloadedAt(meta.getDownloadedAt())
                .timeUpdated(meta.getTimeUpdated())
                .build();
    }
}