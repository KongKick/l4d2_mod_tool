package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：快照操作的通用请求体：POST /api/v1/snapshots/rename（改名，需 id + name）与 /delete（删除，仅需 id）。
 * 使用方：trigger 层 SnapshotController#rename / #delete。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 快照改名 / 只带 ID 的通用请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SnapshotIdRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 快照 ID（即快照目录名），必填；对应的快照不存在时服务端报参数错误 */
    private String id;
    /** 改名时使用 */
    private String name;
}
