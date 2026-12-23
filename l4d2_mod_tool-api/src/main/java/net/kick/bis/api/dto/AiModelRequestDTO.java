package net.kick.bis.api.dto;

/*
 * 文件职责：向模型配置主表添加模型 ID 的请求 DTO。
 * 所属层：api。
 */

import lombok.Data;

/**
 * 添加模型请求。
 */
@Data
public class AiModelRequestDTO {

    /** 模型 ID（同时作为请求里的 model 字段） */
    private String modelName;
}