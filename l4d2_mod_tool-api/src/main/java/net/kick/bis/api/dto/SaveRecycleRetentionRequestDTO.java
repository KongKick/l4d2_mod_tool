package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：保存回收站自动清理天数，对应 POST /api/v1/toolConfig/recycleRetention。
 * 使用方：trigger 层 ToolConfigController。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 保存回收站保留天数请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveRecycleRetentionRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 保留天数：0 表示永不自动清理 */
    private Integer days;
}
