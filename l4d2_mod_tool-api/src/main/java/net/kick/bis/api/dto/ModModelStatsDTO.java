package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应嵌套 DTO。
 * 职责：单个 Mod（.vpk）的模型统计明细，作为 ModelStatsResultDTO#items 的元素。
 * 使用方：trigger 层 ModelStatsController#scan（由 ModelStatsService 组装）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 单个 Mod（VPK）的模型面数汇总
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ModModelStatsDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** .vpk 文件名（含扩展名），与 ModInfoResponseDTO#fileName 对应 */
    private String fileName;
    /** .vpk 绝对路径 */
    private String filePath;
    /** Mod 标题（addoninfo.txt 的 addontitle，取不到时为文件名） */
    private String title;
    /** 所在位置：root / disabled / workshop，与 ModInfoResponseDTO#location 同义 */
    private String location;
    /** 本 Mod 内成功解析的模型数，单位：个 */
    private int modelCount;
    /** 本 Mod 顶点合计，单位：个 */
    private long totalVertices;
    /** 本 Mod 三角面合计，单位：个 */
    private long totalTriangles;
    /** 模型级明细，元素为 ModelStatDTO；无模型时为空列表 */
    private List<ModelStatDTO> models;
    /** 解析提示（如“未找到 models 目录”“.vpk 解析失败”），正常时为 null */
    private String message;
}
