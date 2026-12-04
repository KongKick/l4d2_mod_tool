package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：数据清理执行结果，作为 POST /api/v1/maintenance/clean 的 Response.data。
 * 使用方：trigger 层 MaintenanceController。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 数据清理结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MaintenanceCleanResultDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 实际删除的条目数 */
    private long removedCount;

    /** 实际释放的字节数 */
    private long freedBytes;

    /** 被清理的类别 key */
    @Builder.Default
    private List<String> cleanedCategories = new ArrayList<>();

    /** 失败项说明；全部成功时为空 */
    @Builder.Default
    private List<String> failures = new ArrayList<>();
}
