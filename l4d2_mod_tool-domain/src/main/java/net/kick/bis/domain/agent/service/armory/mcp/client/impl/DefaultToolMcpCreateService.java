package net.kick.bis.domain.agent.service.armory.mcp.client.impl;

/*
 * 文件职责：MCP 创建责任链的兜底节点——未命中任何具体类型时抛“未找到匹配方法”。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：AppException/ResponseCode（wrench 之外的自定义异常体系）。
 * 被谁调用：DefaultMcpClientFactory 强制挂在链尾。
 * 数据来源/去向：不产生数据；异常向上抛出，阻止装配静默继续。
 * 结构说明：无状态 Spring 单例。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.service.armory.mcp.client.ToolMcpCreateService;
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
 * MCP 兜底节点：所有具体类型都未命中时抛出“未找到匹配方法”异常
 *
 * <p>职责边界：只负责显式失败，不做降级。
 * <p>生命周期：Spring 单例，排序值 LOWEST_PRECEDENCE（构建时还会被强制置于链尾）。
 * <p>线程安全：无状态。
 * <p>可变状态：无。
 */
@Order(Ordered.LOWEST_PRECEDENCE)
public class DefaultToolMcpCreateService implements ToolMcpCreateService, ILogicHandler<AiAgentConfigTableVO.Module.ChatModel.ToolMcp, DynamicContext, List<ToolCallback>> {
    /**
     * @param toolMcp 未被任何具体类型命中的配置
     * @return 不会返回
     * @throws AppException 恒抛出 NOT_FOUND_METHOD
     */
    @Override
    public List<ToolCallback> buildToolCallback(AiAgentConfigTableVO.Module.ChatModel.ToolMcp toolMcp) {
        throw new AppException(ResponseCode.NOT_FOUND_METHOD);
    }

    /**
     * 责任链末端：直接以异常终止链路。
     *
     * @param requestParameter MCP 配置
     * @param dynamicContext 链路上下文（未使用）
     * @return 不会返回
     * @throws AppException 恒抛出 NOT_FOUND_METHOD
     */
    @Override
    public List<ToolCallback> apply(AiAgentConfigTableVO.Module.ChatModel.ToolMcp requestParameter, DynamicContext dynamicContext) throws Exception {
        return stop(requestParameter,dynamicContext,buildToolCallback(requestParameter));
    }
}
