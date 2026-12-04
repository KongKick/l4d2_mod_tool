package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：导出 ZIP 的执行结果，作为 POST /api/v1/mods/export-zip 的 Response.data。
 * 使用方：trigger 层 ModController#exportZip（由 ModExportService#exportZip 返回后映射）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 导出 ZIP 结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExportZipResultDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 生成的 ZIP 绝对路径 */
    private String outputPath;

    /** 请求导出的文件数 */
    private int totalFiles;

    /** 实际写入成功的 VPK 数 */
    private int exportedFiles;
}
