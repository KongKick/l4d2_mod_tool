package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：批量启用/禁用的单项结果，作为 POST /api/v1/mods/batch 的 Response.data 列表元素。
 * 使用方：trigger 层 ModController#batch（由 ModManageService#batchToggle 返回后映射）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 批量操作单项结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BatchOpResultDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 文件名 */
    private String fileName;

    /** success / failed */
    private String status;

    /** 说明信息 */
    private String message;
}
