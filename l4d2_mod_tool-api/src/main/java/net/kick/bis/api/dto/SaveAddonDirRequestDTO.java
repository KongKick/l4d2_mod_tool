package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“保存 addons 目录”接口的请求体，对应 POST /api/v1/toolConfig/addonDir。
 * 使用方：trigger 层 ToolConfigController#saveAddonDir，校验目录存在后写入 domain.cfgStore.service.ToolConfigStore（本地 JSON 配置）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 保存 addons 目录请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveAddonDirRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 待保存的目录绝对路径 */
    private String path;
}
