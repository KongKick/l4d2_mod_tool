package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“切换单个 Mod 启用状态”接口的请求体，对应 POST /api/v1/mods/toggle。
 * 使用方：trigger 层 ModController#toggle，校验非空后交给 ModManageService#toggle（在 root 与 disabled 目录间移动文件）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 切换 Mod 启用状态请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToggleModRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** addons 根目录或 disabled 目录下的 .vpk 文件名 */
    private String fileName;

    /**
     * 文件绝对路径（可选）。
     *
     * <p>根目录与 workshop 可能同时存在同名 VPK，仅凭文件名无法区分；
     * 删除等破坏性操作应带上路径精确定位。
     */
    private String filePath;
}
