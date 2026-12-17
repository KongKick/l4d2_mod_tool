package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：VPK 内 .nav 导航网格文件的只读预览。
 * 使用方：GET /api/v1/mods/vpk/nav 与编辑会话读取接口。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/** VPK 内 NAV 导航网格文件预览结果 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkNavPreviewDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 条目完整路径 */
    private String path;
    /** NAV 文件完整大小（字节） */
    private Long fileSize;
    /** NAV 主版本号 */
    private Integer formatVersion;
    /** NAV 子版本号 */
    private Integer subVersion;
    /** 是否解析成功 */
    private Boolean decodable;
    /** 解析失败原因 */
    private String reason;
    /** 是否经过 nav_analyze 分析 */
    private Boolean analyzed;
    /** L4D2 头部附带的导航名称 */
    private String navName;
    /** 调用点（Place）名称列表 */
    private List<String> places;
    /** 区域总数 */
    private Integer areaCount;
    /** 梯子总数 */
    private Integer ladderCount;
    /** 隐藏点总数 */
    private Integer hidingSpotCount;
    /** 有向连接边总数 */
    private Integer connectionCount;
    /** 孤立区域数量 */
    private Integer isolatedAreaCount;
    /** 区域明细是否被截断 */
    private Boolean areasTruncated;
    /** 坐标包围盒 */
    private VpkNavBoundsDTO bounds;
    /** 区域摘要列表 */
    private List<VpkNavAreaDTO> areas;
    /** 梯子列表 */
    private List<VpkNavLadderDTO> ladders;
}