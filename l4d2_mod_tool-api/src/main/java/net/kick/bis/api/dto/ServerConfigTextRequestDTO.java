package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载「粘贴导入」的请求体，对应 POST /api/v1/servers/config/import-text，正文为用户从剪贴板粘贴的 JSON 文本。
 * 使用方：trigger 层 ServerController#importText，文本交给 domain 的 ServerRegistryService 解析入库。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 服务器配置文本导入请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ServerConfigTextRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 配置 JSON 文本，必填；支持导出包对象、只含 servers 的对象与裸数组 */
    private String json;
}
