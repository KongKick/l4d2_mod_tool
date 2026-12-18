package net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— Source 模型预览摘要。
 * 说明：骨骼、部件、序列等逐项明细不返回，只保留模型名称、规模统计与材质/序列名称。
 */

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.util.List;

/**
 * 模型预览摘要（AI 工具返回视图）。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpModelPreview {

    /** 是否可以解码 */
    private boolean decodable;

    /** 不可解码时的原因 */
    private String reason;

    /** VPK 内条目路径 */
    private String path;

    /** 模型内部名称 */
    private String modelName;

    /** MDL 格式版本 */
    private int formatVersion;

    /** MDL 字节数 */
    private long mdlSize;

    /** MDL 条目路径 */
    private String mdlPath;

    /** VVD 顶点文件条目路径 */
    private String vvdPath;

    /** VTX 索引文件条目路径 */
    private String vtxPath;

    /** PHY 物理文件条目路径 */
    private String phyPath;

    /** 顶点数量 */
    private int vertexCount;

    /** 三角面数量 */
    private int triangleCount;

    /** 骨骼数量 */
    private int boneCount;

    /** 序列数量 */
    private int sequenceCount;

    /** 材质名称列表 */
    private List<String> materialNames;

    /** 序列名称列表 */
    private List<String> sequences;

    /** 解析过程中的警告信息 */
    private List<String> warnings;
}