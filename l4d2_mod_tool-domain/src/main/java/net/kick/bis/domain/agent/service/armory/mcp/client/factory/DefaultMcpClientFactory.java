package net.kick.bis.domain.agent.service.armory.mcp.client.factory;

/*
 * 文件职责：MCP 工具创建责任链工厂——按 @Order 排序各类型创建服务，并把 Default 兜底节点固定在链尾。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：wrench 的 LinkArmory/ILogicHandler、Spring AI ToolCallback。
 * 被谁调用：ChatModelNode 取 getLogicLink() 后逐条配置 apply。
 * 数据来源/去向：配置中的 tool-mcp-list → 链上首个命中的创建服务 → ToolCallback 列表。
 * 结构说明：构造函数注入所有实现（含兜底），排序后构建一条有状态链表（单例共用）。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.service.armory.mcp.client.impl.DefaultToolMcpCreateService;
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

/**
 * MCP 工具创建工厂：按 @Order 把各类型创建服务串成责任链，按配置类型路由，
 * Default 作为兜底节点固定在链尾
 *
 * <p>职责边界：只负责组装链路，不感知具体 MCP 协议。
 * <p>生命周期：Spring 单例；构造时一次性建链。
 * <p>线程安全：链表本身只读（仅构建期修改）；各 handler 无状态，可并发 apply。
 * <p>可变状态：logicLink 在构造后不再变更。
 */
@Slf4j
@Component
public class DefaultMcpClientFactory extends LinkArmory<AiAgentConfigTableVO.Module.ChatModel.ToolMcp, DynamicContext, List<ToolCallback>> {

    /**
     * 组装 MCP 创建责任链。
     * TODO(重构): 通过 getLogicLink() 把内部链表暴露给 ChatModelNode 直接 apply，绕过了工厂封装
     * （调用方还要自己 new DynamicContext）；建议提供 build(List<ToolMcp>) 之类的方法封装入口。
     *
     * @param logicHandlers 容器中所有 MCP 创建实现（含兜底）
     * @param defaultToolMcpCreateService 兜底实现，强制追加到链尾
     */
    public DefaultMcpClientFactory(
            List<ILogicHandler<AiAgentConfigTableVO.Module.ChatModel.ToolMcp, DynamicContext, List<ToolCallback>>> logicHandlers,
            DefaultToolMcpCreateService defaultToolMcpCreateService) {
        super(String.join(StrConstants.UNDER_LINE, "MCP_CREATE_FACTORY", UUID.randomUUID().toString()), orderedHandlers(logicHandlers));
        // 兜底节点强制置于链表末尾，不受 Bean 注入顺序影响
        getLogicLink().addLast(defaultToolMcpCreateService);
    }

    @SuppressWarnings("unchecked")
    private static ILogicHandler<AiAgentConfigTableVO.Module.ChatModel.ToolMcp, DynamicContext, List<ToolCallback>>[] orderedHandlers(
            List<ILogicHandler<AiAgentConfigTableVO.Module.ChatModel.ToolMcp, DynamicContext, List<ToolCallback>>> logicHandlers) {
        List<ILogicHandler<AiAgentConfigTableVO.Module.ChatModel.ToolMcp, DynamicContext, List<ToolCallback>>> sorted = new ArrayList<>(logicHandlers);
        // 按 @Order/Ordered 排序，保证 Local -> SSE -> Stdio 的稳定顺序
        AnnotationAwareOrderComparator.sort(sorted);
        // Default 是兜底节点，从常规排序中剔除，避免误插中间
        sorted.removeIf(handler -> handler instanceof DefaultToolMcpCreateService);
        return sorted.toArray(new ILogicHandler[0]);
    }
}
