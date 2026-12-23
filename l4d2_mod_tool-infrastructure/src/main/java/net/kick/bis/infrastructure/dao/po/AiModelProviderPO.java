package net.kick.bis.infrastructure.dao.po;

/*
 * 文件职责：ai_model_provider（模型配置主表）的持久化对象。
 * 所属层：infrastructure / dao.po。
 * 数据流：AiModelProviderRepositoryImpl ↔ 本 PO ↔ ai_model_provider 表。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 模型配置主表（ai_model_provider）持久化对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiModelProviderPO {

    /** 自增主键 */
    private Long id;

    /** 配置名称 */
    private String name;

    /** 模型接口 Base URL */
    private String baseUrl;

    /** 模型接口密钥（只存主表，不进入接口返回） */
    private String apiKey;

    /** 对话补全路径 */
    private String completionsPath;

    /** 向量接口路径 */
    private String embeddingsPath;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 最后更新时间 */
    private LocalDateTime updateTime;
}