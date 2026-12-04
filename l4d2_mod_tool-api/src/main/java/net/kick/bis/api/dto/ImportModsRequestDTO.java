package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“导入 Mod”接口的请求体，对应 POST /api/v1/mods/import。
 * 使用方：trigger 层 ModController#importMods，路径列表交给 domain 的 ModImportService#importPaths 复制到 addons 目录。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 批量导入 Mod 请求（拖拽或文件选择得到的本机绝对路径）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ImportModsRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 待导入文件绝对路径列表（.vpk 或 .zip） */
    private List<String> paths;
}
