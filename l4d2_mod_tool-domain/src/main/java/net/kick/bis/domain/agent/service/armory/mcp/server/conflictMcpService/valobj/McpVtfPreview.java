package net.kick.bis.domain.agent.service.armory.mcp.server.conflictMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— .vtf 贴图预览摘要。
 * 说明：只返回元信息，不返回 PNG 字节（模型无法消费二进制）。
 */

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/**
 * VTF 贴图预览摘要（AI 工具返回视图）。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpVtfPreview {

    /** VPK 内条目路径 */
    private String path;

    /** 贴图宽度 */
    private int width;

    /** 贴图高度 */
    private int height;

    /** 像素格式名称 */
    private String formatName;

    /** mipmap 层数 */
    private int mipmapCount;

    /** 帧数 */
    private int frames;

    /** 是否可以解码预览 */
    private boolean decodable;

    /** 不可解码时的原因 */
    private String reason;
}