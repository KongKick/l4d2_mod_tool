package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：回收站恢复结果，作为 POST /api/v1/recycle/restore 的 Response.data。
 * 使用方：trigger 层 RecycleController。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 回收站恢复结果响应
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecycleRestoreResultResponseDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 成功恢复数 */
    private Integer restored;

    /** 因冲突跳过数 */
    private Integer skipped;

    /** 失败数 */
    private Integer failed;

    /** 逐条消息 */
    @Builder.Default
    private List<String> messages = new ArrayList<>();
}
