package net.kick.bis.domain.mod.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.ModLocationEnum;

import java.util.List;

/**
 * 单个 Mod（VPK）的模型面数汇总
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ModModelStats{
    /** .vpk 文件名（含扩展名），与 ModInfoResponseDTO#fileName 对应 */
    private String fileName;
    /** .vpk 绝对路径 */
    private String filePath;
    /** Mod 标题（addoninfo.txt 的 addontitle，取不到时为文件名） */
    private String title;
    /** 所在位置：ROOT / DISABLED / WORKSHOP，与 ModInfoResponseDTO#location 同义 */
    private ModLocationEnum location;
    /** 本 Mod 内成功解析的模型数，单位：个 */
    private int modelCount;
    /** 本 Mod 顶点合计，单位：个 */
    private long totalVertices;
    /** 本 Mod 三角面合计，单位：个 */
    private long totalTriangles;
    /** 模型级明细，元素为 ModelStatDTO；无模型时为空列表 */
    private List<ModelStat> models;
    /** 解析提示（如“未找到 models 目录”“.vpk 解析失败”），正常时为 null */
    private String message;
}
