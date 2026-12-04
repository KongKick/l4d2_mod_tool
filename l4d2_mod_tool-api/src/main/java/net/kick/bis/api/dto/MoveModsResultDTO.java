package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：移动 Mod 文件的逐项汇总结果，作为 POST /api/v1/mods/move 的 Response.data。
 * 使用方：trigger 层 ModController#move（由 ModManageService#moveToDirectory 返回后映射）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 移动 Mod 文件结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MoveModsResultDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 成功移动的 VPK 数 */
    private int successCount;

    /** 失败数，等于 errors 的长度 */
    private int failCount;

    /** 失败说明（中文），逐文件拼接错误原因 */
    private List<String> errors;
}
