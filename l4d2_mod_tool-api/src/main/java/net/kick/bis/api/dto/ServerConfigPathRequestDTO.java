package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载「导入/导出服务器配置文件」的请求体，对应 POST /api/v1/servers/config/import-file 与 /config/export。
 * 使用方：trigger 层 ServerController#importFile / #export，路径交给 domain 的 ServerRegistryService 读写。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 服务器配置文件路径请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ServerConfigPathRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 本地 JSON 文件绝对路径，必填；导入时读取，导出时覆盖写入 */
    private String path;
}
