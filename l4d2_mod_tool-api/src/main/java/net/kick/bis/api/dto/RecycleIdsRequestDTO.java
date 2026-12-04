package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：回收站批量操作请求，作为 purge / restore / plan 接口的请求体。
 * 使用方：trigger 层 RecycleController。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 回收站批量操作请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecycleIdsRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 条目 ID 列表 */
    private List<String> ids;
}
