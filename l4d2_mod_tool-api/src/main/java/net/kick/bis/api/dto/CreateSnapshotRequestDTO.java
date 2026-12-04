package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“创建 Mod 快照”接口的请求体，对应 POST /api/v1/snapshots。
 * 使用方：trigger 层 SnapshotController#create，校验 type 后交给 domain.snapshot.service.SnapshotService#create。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 创建快照请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateSnapshotRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 显示名称 */
    private String name;
    /** filename / full */
    private String type;
}
