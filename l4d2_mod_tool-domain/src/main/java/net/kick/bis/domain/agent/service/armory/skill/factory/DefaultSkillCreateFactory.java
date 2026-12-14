package net.kick.bis.domain.agent.service.armory.skill.factory;

/*
 * 文件职责：技能创建责任链工厂——按 @Order 排序实现，并把 Default 兜底节点放在链尾。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：wrench 的 LinkArmory/ILogicHandler、Spring AI ToolCallback。
 * 被谁调用：ChatModelNode 取 getLogicLink() 逐条技能配置 apply。
 * 数据来源/去向：skill-list 配置 → 首个命中的创建服务 → ToolCallback。
 * 结构说明：与 DefaultMcpClientFactory 结构对称，单例共享同一条链。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.service.armory.mcp.client.impl.DefaultToolMcpCreateService;
import net.kick.bis.domain.agent.service.armory.skill.impl.DefaultSkillCreateService;
import net.kick.bis.types.common.Constants;
import net.kick.bis.types.common.StrConstants;
import net.kick.bis.wrench.structure.link.multiple.DynamicContext;
import net.kick.bis.wrench.structure.link.multiple.LinkArmory;
import net.kick.bis.wrench.structure.link.multiple.handler.ILogicHandler;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Slf4j
@Component
/**
 * 技能创建工厂：按 @Order 把各类型创建服务串成责任链，按技能类型路由，
 * Default 作为兜底节点固定在链尾
 *
 * <p>职责边界：只组装链路，不解析技能内容。
 * <p>生命周期：Spring 单例，构造时一次性建链。
 * <p>线程安全：链路构建后只读；handler 无状态。
 * <p>可变状态：logicLink 构造后不变。
 */
public class DefaultSkillCreateFactory extends LinkArmory<AiAgentConfigTableVO.Module.ChatModel.Skill, DynamicContext, List<ToolCallback>> {

    /**
     * 组装技能创建责任链（兜底实现追加到链尾）。
     *
     * @param logicHandlers 容器中所有技能创建实现（含兜底）
     * @param defaultSkillCreateService 兜底实现
     */
    public DefaultSkillCreateFactory(
            List<ILogicHandler<AiAgentConfigTableVO.Module.ChatModel.Skill, DynamicContext, List<ToolCallback>>> logicHandlers,
            DefaultSkillCreateService defaultSkillCreateService
            ) {
        super(String.join(StrConstants.UNDER_LINE,"SKILL_CREATE_FACTORY", UUID.randomUUID().toString()), orderedHandlers(logicHandlers));
        getLogicLink().add(defaultSkillCreateService);
    }

    @SuppressWarnings("unchecked")
    private static ILogicHandler<AiAgentConfigTableVO.Module.ChatModel.Skill, DynamicContext, List<ToolCallback>>[] orderedHandlers(
            List<ILogicHandler<AiAgentConfigTableVO.Module.ChatModel.Skill, DynamicContext, List<ToolCallback>>> logicHandlers
    ){
        ArrayList<ILogicHandler<AiAgentConfigTableVO.Module.ChatModel.Skill, DynamicContext, List<ToolCallback>>> orderedList = new ArrayList<>(logicHandlers);
        AnnotationAwareOrderComparator.sort(orderedList);
        orderedList.removeIf(handler -> handler instanceof DefaultSkillCreateService);
        return orderedList.toArray(new ILogicHandler[0]);
    }
}
