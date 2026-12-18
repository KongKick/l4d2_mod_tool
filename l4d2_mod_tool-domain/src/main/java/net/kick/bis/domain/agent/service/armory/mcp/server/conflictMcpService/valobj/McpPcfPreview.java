package net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— .pcf 粒子文件预览摘要。
 */

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.util.List;

/**
 * PCF 粒子文件预览摘要（AI 工具返回视图）。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpPcfPreview {

    /** VPK 内条目路径 */
    private String path;

    /** 编码版本 */
    private int encodingVersion;

    /** 版本展示文案 */
    private String formatLabel;

    /** 元素总数 */
    private int elementCount;

    /** 粒子系统数量 */
    private int systemCount;

    /** 是否可以解码 */
    private boolean decodable;

    /** 不可解码时的原因 */
    private String reason;

    /** 粒子系统名称列表 */
    private List<String> systemNames;
}