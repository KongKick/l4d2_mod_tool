package net.kick.bis.domain.agent.service.armory.mcp.server.modImportMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：单个源文件导入结果视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 单个源文件的导入结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpModImportItem {

    /** 源文件路径 */
    private String source;

    /** 目标文件名（zip 场景为压缩包内第一个导入的 VPK） */
    private String fileName;

    /** 状态：imported / skipped / failed */
    private String status;

    /** 状态中文描述：已导入 / 已跳过 / 失败 */
    private String statusDesc;

    /** 面向用户的说明 */
    private String message;
}