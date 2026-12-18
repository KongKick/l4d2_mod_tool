package net.kick.bis.domain.agent.service.armory.mcp.server.downloadMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— deleteDownload 工具返回值。
 */

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.util.List;

/**
 * 删除下载文件结果（AI 工具返回视图）。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpDownloadDeleteResult {

    /** 是否已删除磁盘文件 */
    private boolean deleted;

    /** 是否命中多个候选，需要用户选择后带 chosenPath 重试 */
    private boolean needChoose;

    /** 结果提示信息 */
    private String message;

    /** 候选文件列表（needChoose=true 时非空） */
    private List<McpDownloadDeleteCandidate> candidates;
}