package net.kick.bis.api.dto;

/*
 * 文件职责：冲突文件导出请求（.nuc → .nut、模型 → OBJ）。
 * 所属层：api 层 DTO；由 ConflictFileController 接收。
 */

import lombok.Data;

/**
 * 冲突文件导出请求。
 */
@Data
public class ConflictExportRequestDTO {

    /** 冲突组中目标 Mod 的 VPK 绝对路径 */
    private String vpkPath;

    /** VPK 内部条目路径 */
    private String filePath;

    /** 导出目标绝对路径（桌面端保存对话框选择） */
    private String targetPath;
}