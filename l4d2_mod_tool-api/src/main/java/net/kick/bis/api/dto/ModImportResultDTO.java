package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：单个文件的导入结果，作为 POST /api/v1/mods/import 的 Response.data 列表元素。
 * 使用方：trigger 层 ModController#importMods（由 ModImportService#importPaths 返回的记录映射）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 单个文件的导入结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ModImportResultDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 来源文件路径 */
    private String source;

    /** 导入后的文件名（压缩包场景为其中首个 VPK 名） */
    private String fileName;

    /** imported / skipped / failed */
    private String status;

    /** 说明信息 */
    private String message;
}
