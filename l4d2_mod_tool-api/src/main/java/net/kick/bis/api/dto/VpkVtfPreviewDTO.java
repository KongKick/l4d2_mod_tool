package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：VPK 内 .vtf 贴图的解析元信息与解码后的 PNG（base64）。
 * 使用方：GET /api/v1/mods/vpk/vtf 与编辑会话读取接口。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** VPK 内 VTF 贴图预览结果 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkVtfPreviewDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 条目完整路径 */
    private String path;
    /** 贴图宽度（像素） */
    private Integer width;
    /** 贴图高度（像素） */
    private Integer height;
    /** VTF 图像格式枚举值 */
    private Integer formatCode;
    /** 格式名称 */
    private String formatName;
    /** mipmap 层数 */
    private Integer mipmapCount;
    /** 帧数 */
    private Integer frames;
    /** VTF flags 位掩码 */
    private Long flags;
    /** 是否成功解码 */
    private Boolean decodable;
    /** 无法解码时的原因 */
    private String reason;
    /** 解码后的 PNG（base64）；无法解码时为 null */
    private String imageBase64;
}