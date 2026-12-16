package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：VPK 内 .pcf 粒子文件的只读结构预览。
 * 使用方：GET /api/v1/mods/vpk/pcf 与编辑会话读取接口。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/** VPK 内 PCF 粒子文件预览结果 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkPcfPreviewDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 条目完整路径 */
    private String path;
    /** DMX 二进制编码版本号 */
    private Integer encodingVersion;
    /** DMX 格式标识，例如 "pcf 2" */
    private String formatLabel;
    /** 元素总数 */
    private Integer elementCount;
    /** 粒子系统数量 */
    private Integer systemCount;
    /** 是否解析成功 */
    private Boolean decodable;
    /** 解析失败原因 */
    private String reason;
    /** 粒子系统定义列表 */
    private List<VpkPcfSystemDTO> systems;
}