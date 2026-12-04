package net.kick.bis.domain.agent.service.armory.mcp.client.impl;

/*
 * 文件职责：stdio 型 MCP 创建服务——以配置的命令启动本地子进程并通过标准输入输出通信。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：MCP SDK（StdioClientTransport/JacksonMcpJsonMapper）、Spring AI SyncMcpToolCallbackProvider。
 * 被谁调用：DefaultMcpClientFactory 责任链（@Order(300)），由 ChatModelNode 触发。
 * 数据来源/去向：配置 stdio.serverParameters（命令/参数/环境变量）→ 本地子进程 → 工具回调。
 * 结构说明：每次 build 会真正拉起一个子进程，进程句柄未保存。
 */

import com.fasterxml.jackson.databind.ObjectMapper;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.ServerParameters;
import io.modelcontextprotocol.client.transport.StdioClientTransport;
import io.modelcontextprotocol.json.jackson.JacksonMcpJsonMapper;
import io.modelcontextprotocol.spec.McpSchema;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.service.armory.mcp.client.ToolMcpCreateService;
import net.kick.bis.wrench.structure.link.multiple.DynamicContext;
import net.kick.bis.wrench.structure.link.multiple.handler.ILogicHandler;
import org.springframework.ai.mcp.SyncMcpToolCallbackProvider;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

@Slf4j
@Service
/**
 * 标准输入输出 MCP 创建服务：启动本地子进程并通过 stdio 协议建立连接
 *
 * <p>职责边界：只处理 stdio 配置分支。
 * <p>生命周期：Spring 单例，排序值 300。
 * <p>线程安全：无状态字段；子进程生命周期由 MCP SDK 内部管理，本类不持有句柄。
 * <p>可变状态：无。
 */
@Order(300)
public class StdioToolMcpCreateService implements ToolMcpCreateService, ILogicHandler<AiAgentConfigTableVO.Module.ChatModel.ToolMcp, DynamicContext,List<ToolCallback>> {
    /**
     * 构建 stdio 工具回调。
     * TODO(重构): 每次 build 都会启动新的子进程且不保存 McpSyncClient 引用，装配重复执行时会残留
     * 多个子进程无法回收；建议缓存客户端并在应用关闭/重装配时 close。
     *
     * @param toolMcp 含 stdio 命令/参数/环境变量的配置
     * @return 子进程 MCP 暴露的工具回调列表
     * @throws RuntimeException 子进程启动或 initialize 失败时
     * 副作用：在宿主机上启动本地进程。
     */
    @Override
    public List<ToolCallback> buildToolCallback(AiAgentConfigTableVO.Module.ChatModel.ToolMcp toolMcp) {
        AiAgentConfigTableVO.Module.ChatModel.ToolMcp.StdioServerParameters stdio = toolMcp.getStdio();
        AiAgentConfigTableVO.Module.ChatModel.ToolMcp.StdioServerParameters.ServerParameters stdioServerParameters = stdio.getServerParameters();
        ServerParameters serverParameters = ServerParameters.builder(stdioServerParameters.getCommend())
            .args(stdioServerParameters.getArgs())
            .env(stdioServerParameters.getEnv())
            .build();

        StdioClientTransport stdioClientTransport = new StdioClientTransport(serverParameters, new JacksonMcpJsonMapper(new ObjectMapper()));

        McpSyncClient mcpSyncClient = McpClient.sync(stdioClientTransport)
            .requestTimeout(Duration.ofSeconds(stdio.getRequestTimeout()))
            .build();
        McpSchema.InitializeResult initialize = mcpSyncClient.initialize();
        log.info("标准mcp工具初始化完成{}",initialize);
        return SyncMcpToolCallbackProvider.syncToolCallbacks(Collections.singletonList(mcpSyncClient));
    }

    /**
     * 责任链节点：配置了 stdio 才处理，否则交给下一节点。
     *
     * @param requestParameter MCP 配置
     * @param dynamicContext 链路上下文（未使用）
     * @return 工具回调列表
     * @throws Exception 构建失败时抛出
     */
    @Override
    public List<ToolCallback> apply(AiAgentConfigTableVO.Module.ChatModel.ToolMcp requestParameter, DynamicContext dynamicContext) throws Exception {
        AiAgentConfigTableVO.Module.ChatModel.ToolMcp.StdioServerParameters stdio = requestParameter.getStdio();
        if (Objects.isNull(stdio)) return next(requestParameter, dynamicContext);
        return stop(requestParameter,dynamicContext,buildToolCallback(requestParameter));
    }
}
