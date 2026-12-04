package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“重命名 Mod 文件”接口的请求体，对应 POST /api/v1/mods/rename。
 * 使用方：trigger 层 ModController#rename，校验非空后交给 ModManageService#rename。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 重命名 Mod 文件请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RenameModRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 原 .vpk 文件名 */
    private String fileName;

    /** 新的 .vpk 文件名（仅 base name，需保留扩展名） */
    private String newFileName;
}
