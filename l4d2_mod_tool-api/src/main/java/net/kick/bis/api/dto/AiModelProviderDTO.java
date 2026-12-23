package net.kick.bis.api.dto;

/*
 * 文件职责：模型配置库主表对外 DTO（脱敏：永不返回 apiKey 明文）。
 * 所属层：api。
 */

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 模型配置主表视图。
 */
@Data
public class AiModelProviderDTO {

    /** 主表 ID */
    private Long id;

    /** 配置名称 */
    private String name;

    /** 模型接口 Base URL */
    private String baseUrl;

    /** 主表是否已配置 API Key（不返回密钥本身） */
    private Boolean apiKeySet = false;

    /** 对话补全路径 */
    private String completionsPath;

    /** 向量接口路径 */
    private String embeddingsPath;

    /** 主表下的模型 ID 列表（子表 model_name） */
    private List<String> models = new ArrayList<>();

    /** 本次写入后自动重新应用引用智能体的失败说明；读取接口为空列表 */
    private List<String> warnings = new ArrayList<>();
}