package net.kick.bis.domain.agent.service.armory.mcp.server.updateMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：版本检查结果视图（更新说明最多 2000 字符并带截断标记）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 版本检查结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpUpdateCheckResult {

    /** 状态：pending（待检查）/ ok（检查完成）/ error（检查失败） */
    private String state;
    /** 状态中文描述 */
    private String stateDesc;
    /** 最新 Release 版本号（如 v0.4.6）；pending/error 时为 null */
    private String latestVersion;
    /** Release 页面地址 */
    private String releaseUrl;
    /** 安装包文件名 */
    private String assetName;
    /** 安装包下载直链 */
    private String assetUrl;
    /** 安装包字节数 */
    private Long assetSize;
    /** Release 发布时间（ISO-8601） */
    private String publishedAt;
    /** 更新说明（Markdown 原文，最多 2000 字符） */
    private String notes;
    /** 更新说明是否被截断 */
    private boolean notesTruncated;
    /** 失败原因；成功时为 null */
    private String message;
}