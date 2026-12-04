package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：回收站恢复请求，作为 POST /api/v1/recycle/restore 的请求体。
 * 使用方：trigger 层 RecycleController。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 回收站恢复请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecycleRestoreRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 待恢复条目 ID 列表 */
    private List<String> ids;

    /** 自定义恢复目录；null 或空表示还原到原位置 */
    private String targetRoot;

    /** 冲突策略：skip / overwrite / rename；缺省按 skip */
    private String strategy;
}
