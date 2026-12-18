package net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— .bsp 地图文件预览摘要。
 * 说明：只保留关键统计与地图属性，实体/贴图/凸包等大列表不返回给模型。
 */

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.util.Map;

/**
 * BSP 地图预览摘要（AI 工具返回视图）。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpBspPreview {

    /** VPK 内条目路径 */
    private String path;

    /** 文件字节数 */
    private long fileSize;

    /** BSP 格式版本 */
    private int formatVersion;

    /** 是否可以解码 */
    private boolean decodable;

    /** 不可解码时的原因 */
    private String reason;

    /** 实体数量 */
    private int entityCount;

    /** 实体类数量 */
    private int entityClassCount;

    /** 贴图总数 */
    private int textureTotalCount;

    /** 平面数量 */
    private int planeCount;

    /** 顶点数量 */
    private int vertexCount;

    /** 面数量 */
    private int faceCount;

    /** 模型数量 */
    private int modelCount;

    /** 画刷数量 */
    private int brushCount;

    /** 叶子节点数量 */
    private int leafCount;

    /** 节点数量 */
    private int nodeCount;

    /** 区域数量 */
    private int areaCount;

    /** 立方体贴图数量 */
    private int cubemapCount;

    /** 覆盖层数量 */
    private int overlayCount;

    /** 地图属性键值（如 map、compiled 等） */
    private Map<String, String> mapProperties;
}