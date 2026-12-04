package net.kick.bis.domain.agent.service.armory.node;

/*
 * 文件职责：AI 接口节点——按配置构建 OpenAiApi 并放入上下文，再进入会话模型节点。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：Spring AI 的 OpenAiApi（领域层直接构造具体实现）。
 * 被谁调用：RootNode.get 指定为下一跳。
 * 数据来源/去向：配置 module.aiApi（baseUrl/apiKey/path）→ OpenAiApi → 存入 DynamicContext。
 * 结构说明：无状态 Spring 单例，产物放在每次装配的上下文里。
 */

import net.kick.bis.domain.agent.model.entity.ArmoryCommandEntity;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRegisterVO;
import net.kick.bis.domain.agent.service.armory.AbstractArmorySupport;
import net.kick.bis.domain.agent.service.armory.factory.DefaultArmoryFactory;
import net.kick.bis.wrench.structure.tree.StrategyHandler;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * AI 接口节点：根据配置构建 OpenAiApi 并放入上下文，随后装配会话模型
 *
 * <p>职责边界：只做“配置 → OpenAiApi”的转换。
 * <p>生命周期：Spring 单例（@Service）。
 * <p>线程安全：无状态。
 * <p>可变状态：无；产物写入本次 DynamicContext。
 */
@Service
public class AiApiNode extends AbstractArmorySupport {

    @Autowired
    private ChatModelNode chatModelNode;

    /**
     * 构建 OpenAiApi 并写入上下文。
     *
     * @param requestParameter 装配命令
     * @param dynamicContext 装配上下文（写入 openAiApi）
     * @return 下一跳执行结果
     * @throws Exception 下游节点异常
     * 副作用：无外部 IO；apiKey 来自配置（敏感信息，注意不要打印）。
     */
    @Override
    protected AiAgentRegisterVO doApply(ArmoryCommandEntity requestParameter, DefaultArmoryFactory.DynamicContext dynamicContext) throws Exception {
        log.info("Ai Agent 装配操作 - AiApiNode");

        AiAgentConfigTableVO aiAgentConfigTableVO = requestParameter.getAiAgentConfigTableVO();

        AiAgentConfigTableVO.Module.AiApi aiApi = aiAgentConfigTableVO.getModule().getAiApi();

        // TODO(重构): domain 层直接构造 Spring AI 的 OpenAiApi（OpenAI 协议、鉴权细节写死在领域节点），
        // 换成其他模型厂商需改领域代码；建议下沉到基础设施适配层，领域只依赖“模型端点”抽象。
        OpenAiApi openAiApi = OpenAiApi.builder()
                .baseUrl(aiApi.getBaseUrl())
                .apiKey(aiApi.getApiKey())
                .completionsPath(aiApi.getCompletionsPath())
                .embeddingsPath(aiApi.getEmbeddingsPath())
                .build();

        dynamicContext.setOpenAiApi(openAiApi);

        return router(requestParameter,dynamicContext);
    }

    /**
     * @param requestParameter 装配命令（未使用）
     * @param dynamicContext 装配上下文（未使用）
     * @return 下一跳节点 ChatModelNode
     */
    @Override
    public StrategyHandler<ArmoryCommandEntity, DefaultArmoryFactory.DynamicContext, AiAgentRegisterVO> get(ArmoryCommandEntity requestParameter, DefaultArmoryFactory.DynamicContext dynamicContext) throws Exception {
        return chatModelNode;
    }
}
