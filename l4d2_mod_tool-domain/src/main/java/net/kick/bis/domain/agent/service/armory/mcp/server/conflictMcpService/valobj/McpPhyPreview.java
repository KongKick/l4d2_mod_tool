package net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— .phy 物理碰撞文件预览摘要。
 */

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/**
 * PHY 物理碰撞文件预览摘要（AI 工具返回视图）。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpPhyPreview {

    /** VPK 内条目路径 */
    private String path;

    /** 文件字节数 */
    private long fileSize;

    /** 头部字节数 */
    private int headerSize;

    /** 物理文件 ID */
    private int id;

    /** 碰撞体数量 */
    private int solidCount;

    /** 校验和 */
    private long checksum;

    /** 是否可以解码 */
    private boolean decodable;

    /** 不可解码时的原因 */
    private String reason;

    /** 总质量；无法计算时为 null */
    private Double totalMass;

    /** 根碰撞体名称 */
    private String rootName;
}