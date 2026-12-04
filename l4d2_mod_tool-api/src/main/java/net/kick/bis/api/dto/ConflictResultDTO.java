package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载“Mod 冲突检测”接口的响应数据，对应 GET /api/v1/conflicts 的 Response.data。
 * 使用方：trigger 层 ConflictController#check（由 domain.conflict.service.ConflictService#check 扫描 addons 下所有 VPK 的同名条目后组装）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 冲突检测结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConflictResultDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 发生冲突的文件路径组数（即 conflictGroups 的数量），单位：组 */
    private int totalConflicts;
    /** 参与扫描的 .vpk 数量，单位：个；解析失败的 VPK 不计入其内部条目 */
    private int scannedVpks;
    /** 冲突明细分组列表，元素为 ConflictGroupDTO；无冲突时为空列表 */
    private List<ConflictGroupDTO> conflictGroups;
}
