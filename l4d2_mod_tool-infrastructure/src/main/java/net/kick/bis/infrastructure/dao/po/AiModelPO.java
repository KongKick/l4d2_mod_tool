package net.kick.bis.infrastructure.dao.po;

/*
 * 文件职责：ai_model（模型配置子表）的持久化对象。
 * 所属层：infrastructure / dao.po。
 * 数据流：AiModelProviderRepositoryImpl ↔ 本 PO ↔ ai_model 表。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 模型配置子表（ai_model）持久化对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiModelPO {

    /** 所属主表 ID */
    private Long providerId;

    /** 模型 ID（同时作为请求里的 model 字段） */
    private String modelName;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 最后更新时间 */
    private LocalDateTime updateTime;
}