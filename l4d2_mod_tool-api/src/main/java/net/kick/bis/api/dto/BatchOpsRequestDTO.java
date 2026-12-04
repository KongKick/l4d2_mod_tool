package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“批量启用/禁用”接口的请求体，对应 POST /api/v1/mods/batch。
 * 使用方：trigger 层 ModController#batch，校验 action ∈ {enable, disable} 且 fileNames 非空后交给 ModManageService#batchToggle。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.BatchActionEnum;

import java.io.Serializable;
import java.util.List;

/**
 * 批量启用/禁用请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BatchOpsRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** enable / disable */
    private BatchActionEnum action;

    /** 目标 .vpk 文件名列表 */
    private List<String> fileNames;
}
