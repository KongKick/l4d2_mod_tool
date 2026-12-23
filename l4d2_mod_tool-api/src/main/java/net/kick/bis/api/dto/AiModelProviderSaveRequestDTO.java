package net.kick.bis.api.dto;

/*
 * 文件职责：新建/修改模型配置主表的请求 DTO。
 * 所属层：api。
 */

import lombok.Data;

import java.util.List;

/**
 * 模型配置主表保存请求。
 */
@Data
public class AiModelProviderSaveRequestDTO {

    /** 配置名称 */
    private String name;

    /** 模型接口 Base URL */
    private String baseUrl;

    /**
     * 新的 API Key：
     * 新建时可为空；修改时为空白表示沿用旧密钥，输入新值表示覆盖。
     */
    private String apiKey;

    /** true 表示显式清除已保存的 API Key（修改接口有效） */
    private Boolean clearApiKey;

    /** 对话补全路径；为空时使用默认 v1/chat/completions */
    private String completionsPath;

    /** 向量接口路径；为空时使用默认 v1/embeddings */
    private String embeddingsPath;

    /**
     * 新建时随主表一起入库的模型 ID 列表：
     * 允许为空；重复或非法模型 ID 会在写入前整体校验拒绝，主表与子表在同一事务内提交。
     * 修改接口忽略该字段，已有模型的增删仍走独立接口。
     */
    private List<String> models;
}