package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：VPK 内 .phy 物理碰撞文件的只读信息。
 * 使用方：GET /api/v1/mods/vpk/phy 与编辑会话读取接口。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/** VPK 内 PHY 物理碰撞文件信息 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkPhyInfoDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 条目完整路径 */
    private String path;
    /** 文件大小（字节） */
    private Long fileSize;
    /** 文件头长度，固定为 16 */
    private Integer headerSize;
    /** 格式标识 */
    private Integer id;
    /** 碰撞体数量 */
    private Integer solidCount;
    /** 校验值，与同名 .mdl 一致时说明二者属于同一个模型 */
    private Long checksum;
    /** 是否解析成功 */
    private Boolean decodable;
    /** 解析失败原因；成功时为 null */
    private String reason;
    /** editparams 里的总质量；文本未写时为 null */
    private Double totalMass;
    /** editparams 里的根骨骼名 */
    private String rootName;
    /** 碰撞体列表 */
    private List<VpkPhySolidDTO> solids;
}
