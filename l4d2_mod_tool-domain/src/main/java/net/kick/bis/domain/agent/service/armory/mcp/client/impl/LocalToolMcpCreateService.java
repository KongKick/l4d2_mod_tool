package net.kick.bis.domain.agent.service.armory.mcp.client.impl;

/*
 * 文件职责：本地工具 MCP 创建服务——按配置名从容器取 ToolCallbackProvider，返回其工具回调。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：SpringUtil（静态取 Bean）、Spring AI ToolCallbackProvider。
 * 被谁调用：DefaultMcpClientFactory 责任链（@Order(100)），由 ChatModelNode 触发。
 * 数据来源/去向：配置 local.name → 容器中的 @Tool Bean（如 MyTestMcpService）→ ToolCallback。
 * 结构说明：无状态 Spring 单例。
 */

import com.google.common.collect.Lists;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.service.armory.mcp.client.ToolMcpCreateService;
import net.kick.bis.utils.SpringUtil;
import net.kick.bis.wrench.structure.link.multiple.DynamicContext;
import net.kick.bis.wrench.structure.link.multiple.handler.ILogicHandler;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

@Slf4j
@Service
/**
 * 本地工具 MCP 创建服务：按名称从容器取出 ToolCallbackProvider 并返回其工具回调
 *
 * <p>职责边界：只做“名字 → Bean → 工具回调”的映射。
 * <p>生命周期：Spring 单例，排序值 100（链前部）。
 * <p>线程安全：无状态，可并发调用。
 * <p>可变状态：无。
 */
@Order(100)
public class LocalToolMcpCreateService implements ToolMcpCreateService, ILogicHandler<AiAgentConfigTableVO.Module.ChatModel.ToolMcp, DynamicContext, List<ToolCallback>> {
    /**
     * 构建本地工具回调。
     * TODO(重构): 直接用静态 SpringUtil.getBean(name) 取 Bean，Bean 名来自配置字符串，拼错时只能在运行期失败；
     * 建议注入 ObjectProvider/Map<String, ToolCallbackProvider>，把依赖显式化并便于测试。
     *
     * @param toolMcp 含 local.name 的配置
     * @return 该容器的工具回调列表
     * @throws org.springframework.beans.BeansException 名称未注册时抛出
     */
    @Override
    public List<ToolCallback> buildToolCallback(AiAgentConfigTableVO.Module.ChatModel.ToolMcp toolMcp) {
        AiAgentConfigTableVO.Module.ChatModel.ToolMcp.LocalParameters local = toolMcp.getLocal();
        ToolCallbackProvider localToolCallbackProvider = MethodToolCallbackProvider.builder().toolObjects(SpringUtil.getBean(local.getName())).build();
        log.info("本地mcp工具初始化完成{}",local.getName());
        return Lists.newArrayList(localToolCallbackProvider.getToolCallbacks());
    }

    @Override
    public List<ToolCallback> apply(AiAgentConfigTableVO.Module.ChatModel.ToolMcp requestParameter, DynamicContext dynamicContext) throws Exception {
        AiAgentConfigTableVO.Module.ChatModel.ToolMcp.LocalParameters local = requestParameter.getLocal();
        if (Objects.isNull(local)){
            return next(requestParameter,dynamicContext);
        }
        return stop(requestParameter,dynamicContext,buildToolCallback(requestParameter));
    }
}
