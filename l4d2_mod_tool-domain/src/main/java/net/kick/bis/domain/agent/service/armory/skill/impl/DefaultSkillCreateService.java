package net.kick.bis.domain.agent.service.armory.skill.impl;

/*
 * 文件职责：技能创建责任链的兜底节点——未命中任何类型时抛“未找到匹配方法”。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：AppException/ResponseCode。
 * 被谁调用：DefaultSkillCreateFactory 强制挂在链尾。
 * 数据来源/去向：不产生数据，异常向上抛出。
 * 结构说明：无状态 Spring 单例。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.service.armory.skill.SkillCreateService;
import net.kick.bis.types.enums.ResponseCode;
import net.kick.bis.types.exception.AppException;
import net.kick.bis.wrench.structure.link.multiple.DynamicContext;
import net.kick.bis.wrench.structure.link.multiple.handler.ILogicHandler;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;

import java.util.List;

@Slf4j
@Service
/**
 * 技能兜底节点：没有匹配的技能类型时抛出“未找到匹配方法”异常
 *
 * <p>职责边界：只负责显式失败。
 * <p>生命周期：Spring 单例，排序值 LOWEST_PRECEDENCE（且构建时被强制置于链尾）。
 * <p>线程安全：无状态。
 * <p>可变状态：无。
 */
@Order(Ordered.LOWEST_PRECEDENCE)
public class DefaultSkillCreateService implements SkillCreateService, ILogicHandler<AiAgentConfigTableVO.Module.ChatModel.Skill, DynamicContext, List<ToolCallback>> {
    /**
     * @param skill 未被任何类型命中的技能配置
     * @return 不会返回
     * @throws AppException 恒抛出 NOT_FOUND_METHOD
     */
    @Override
    public List<ToolCallback> buildToolCallback(AiAgentConfigTableVO.Module.ChatModel.Skill skill) {
        throw new AppException(ResponseCode.NOT_FOUND_METHOD);
    }

    /**
     * 责任链末端：直接以异常终止链路。
     *
     * @param requestParameter 技能配置
     * @param dynamicContext 链路上下文（未使用）
     * @return 不会返回
     * @throws AppException 恒抛出 NOT_FOUND_METHOD
     */
    @Override
    public List<ToolCallback> apply(AiAgentConfigTableVO.Module.ChatModel.Skill requestParameter, DynamicContext dynamicContext) throws Exception {
        return stop(requestParameter,dynamicContext,buildToolCallback(requestParameter));
    }
}
