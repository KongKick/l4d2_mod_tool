package net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— .nav 导航网格预览摘要。
 */

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.util.List;

/**
 * NAV 导航网格预览摘要（AI 工具返回视图）。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpNavPreview {

    /** VPK 内条目路径 */
    private String path;

    /** 文件字节数 */
    private long fileSize;

    /** NAV 格式版本 */
    private int formatVersion;

    /** 子版本 */
    private int subVersion;

    /** 是否可以解码 */
    private boolean decodable;

    /** 不可解码时的原因 */
    private String reason;

    /** 是否完成连通性分析 */
    private boolean analyzed;

    /** 导航网格名称 */
    private String navName;

    /** places 列表 */
    private List<String> places;

    /** 导航区域数量 */
    private int areaCount;

    /** 梯子数量 */
    private int ladderCount;

    /** 掩体点数量 */
    private int hidingSpotCount;

    /** 连接数量 */
    private int connectionCount;

    /** 孤立区域数量 */
    private int isolatedAreaCount;
}