package net.kick.bis.domain.agent.model.valobj;

/*
 * 文件职责：模型配置库变更结果——返回最新主表数据与引用智能体自动重新应用时的失败提示。
 * 所属领域：agent。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 模型配置库写入结果。
 *
 * <p>主表保存成功后再尝试重新应用引用它的智能体；单个智能体装配失败会记录到 warnings，
 * 不改变主表的保存结果，也不向调用方抛出，避免一个坏智能体阻断配置更新。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiModelProviderMutationResult {

    /** 保存后的主表配置（含模型列表，apiKey 为服务端内部值） */
    private AiModelProvider provider;

    /** 引用智能体重新应用失败的说明；无失败时为空列表 */
    @Builder.Default
    private List<String> warnings = new ArrayList<>();
}