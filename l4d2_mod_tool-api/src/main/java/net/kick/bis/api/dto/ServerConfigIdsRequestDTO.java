package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载「勾选部分收藏后复制配置」的请求体，对应 POST /api/v1/servers/config/export-text。
 * 使用方：trigger 层 ServerController#exportText，id 集合交给 domain 的 ServerRegistryService 生成 JSON。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 服务器配置文本导出请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ServerConfigIdsRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 只导出这些收藏 id；为空表示导出全部收藏 */
    private List<String> ids;
}
