package net.kick.bis.domain.agent.service.armory.mcp.server.downloadMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— deleteDownload 的候选文件。
 */

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/**
 * 删除下载文件时命中的候选文件（AI 工具返回视图）。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpDownloadDeleteCandidate {

    /** 候选文件绝对路径；用户确认后作为 chosenPath 重新调用 deleteDownload */
    private String path;

    /** 文件名 */
    private String fileName;

    /** 文件字节数 */
    private long sizeBytes;

    /** 匹配原因：记录路径 / 同名文件 / 身份指纹 / 来源匹配 / 大小匹配 */
    private String reason;

    /** 是否为高置信度候选 */
    private boolean confident;
}