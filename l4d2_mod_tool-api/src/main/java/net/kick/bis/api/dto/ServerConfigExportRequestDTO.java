package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载「导出服务器配置到本地文件」的请求体，对应 POST /api/v1/servers/config/export。
 * 使用方：trigger 层 ServerController#exportFile，路径与条目范围交给 domain 的 ServerRegistryService 写出。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 服务器配置导出请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ServerConfigExportRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 目标 JSON 文件绝对路径，必填；目录需已存在 */
    private String path;

    /** 只导出这些收藏 id；为空表示导出全部收藏 */
    private List<String> ids;
}
