package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：数据清理扫描结果，作为 GET /api/v1/maintenance/scan 的 Response.data。
 * 使用方：trigger 层 MaintenanceController；由 MaintenanceDtoConverter 从 domain 模型映射。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 数据清理扫描结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MaintenanceScanResultDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 各个可清理类别；顺序即前端展示顺序 */
    @Builder.Default
    private List<MaintenanceCategoryDTO> categories = new ArrayList<>();

    /** 合计可释放字节数 */
    private long totalBytes;

    /** 合计条目数 */
    private long totalCount;
}
