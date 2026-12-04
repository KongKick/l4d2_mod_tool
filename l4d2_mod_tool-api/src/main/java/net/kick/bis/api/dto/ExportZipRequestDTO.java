package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“导出 ZIP”接口的请求体，对应 POST /api/v1/mods/export-zip。
 * 使用方：trigger 层 ModController#exportZip，校验后交给 domain 的 ModExportService 打包。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 导出 ZIP 请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExportZipRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 目标 .vpk 文件名列表 */
    private List<String> fileNames;

    /** ZIP 输出绝对路径（前端已用保存对话框选定） */
    private String outputPath;

    /** 是否附带同名预览图与 .meta 文件 */
    private Boolean includeExtra;

    /** 是否按 Mod 标题重命名压缩包内条目 */
    private Boolean renameToTitle;
}
