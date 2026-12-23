package net.kick.bis.domain.agent.model.valobj;

/*
 * 文件职责：模型配置库主表领域对象（一组 URL + API Key + 接口路径及其下属模型 ID）。
 * 所属领域：agent。
 * 关键依赖：无。
 * 数据来源/去向：ai_model_provider / ai_model 表 ↔ 本对象；由基础设施层仓储实现转换。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 模型配置库主表对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiModelProvider {

    /** 主表 ID */
    private Long id;

    /** 配置名称（用户可见） */
    private String name;

    /** 模型接口 Base URL */
    private String baseUrl;

    /** 模型接口密钥；仅在服务端内存与主表使用，接口永不返回明文 */
    private String apiKey;

    /** 对话补全接口路径 */
    private String completionsPath;

    /** 向量接口路径 */
    private String embeddingsPath;

    /** 主表下的模型 ID 列表（子表 model_name） */
    @Builder.Default
    private List<String> models = new ArrayList<>();
}