package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：数据清理请求，作为 POST /api/v1/maintenance/clean 的请求体。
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
 * 数据清理请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MaintenanceCleanRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 要清理的类别 key；为空时不做任何事，避免误清全部 */
    @Builder.Default
    private List<String> categories = new ArrayList<>();
}
