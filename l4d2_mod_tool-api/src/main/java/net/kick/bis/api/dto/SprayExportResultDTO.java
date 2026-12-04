package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载“喷漆导出”接口的响应数据，对应 POST /api/v1/tools/spray/export 的 Response.data。
 * 使用方：trigger 层 SprayController#export（由 SprayService#export 返回）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 喷漆导出结果，返回生成的贴图与材质文件位置。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SprayExportResultDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 导出目录绝对路径（即请求的 targetDir） */
    private String outputDir;
    /** 输出基名（不含扩展名）：目标目录重名时服务端会追加 "(1)" 序号或时间戳，可能与请求的 name 不同 */
    private String fileName;
    /** 生成的 .vtf 文件绝对路径（Source 引擎贴图格式） */
    private String vtfPath;
    /** 生成的 .vmt 材质文件绝对路径（引用上面的 vtf） */
    private String vmtPath;
}
