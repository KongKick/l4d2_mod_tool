package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“移动 Mod 文件”接口的请求体，对应 POST /api/v1/mods/move。
 * 使用方：trigger 层 ModController#move，校验后交给 ModManageService#moveToDirectory。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 移动 Mod 文件请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MoveModsRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 目标 .vpk 文件名列表 */
    private List<String> fileNames;

    /** 目标目录绝对路径（前端已用目录选择器选定） */
    private String targetDir;
}
