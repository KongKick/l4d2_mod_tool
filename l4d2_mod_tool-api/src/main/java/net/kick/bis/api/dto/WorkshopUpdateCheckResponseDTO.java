package net.kick.bis.api.dto;

/*
 * 文件职责：手动/自动 Mod 更新检测的结果响应。
 * 所属层：api DTO。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Mod 更新检测结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkshopUpdateCheckResponseDTO {

    /** 是否真正执行了检测 */
    private Boolean checked;

    /** 参与检测的工坊 Mod 数 */
    private Integer checkedCount;

    /** 有新版本的 Mod 数 */
    private Integer updateCount;

    /** 工坊中已不可用的 Mod 数 */
    private Integer unavailableCount;

    /** 失败数 */
    private Integer failedCount;

    /** 有更新的文件名 */
    @Builder.Default
    private List<String> files = new ArrayList<>();

    /** 检测完成时间，RFC3339 */
    private String checkedAt;

    /** 检测完成时间，epoch 毫秒 */
    private Long checkedAtMillis;

    /** 说明；成功时可为空 */
    private String message;
}
