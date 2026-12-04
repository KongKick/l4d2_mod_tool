package net.kick.bis.domain.agent.service.armory.mcp.client.impl;

/*
 * 文件职责：SSE 远程 MCP 创建服务——连接 SSE 端点并转换为 ToolCallback。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：MCP SDK（McpClient/HttpClientSseClientTransport）、Spring AI SyncMcpToolCallbackProvider。
 * 被谁调用：DefaultMcpClientFactory 责任链（@Order(200)），由 ChatModelNode 触发。
 * 数据来源/去向：配置 sse.baseUri → 远端 MCP 服务 → 工具回调。
 * 结构说明：每次 build 新建一个 McpSyncClient（长连接），不缓存。
 */

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientSseClientTransport;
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
 * SSE 远程 MCP 创建服务：连接 SSE 服务端并转换为工具回调
 *
 * <p>职责边界：只处理 sse 配置分支。
 * <p>生命周期：Spring 单例，排序值 200。
 * <p>线程安全：无状态字段；但 build 出的 McpSyncClient 未保存，无法复用/关闭。
 * <p>可变状态：无。
 */
@Order(200)
public class SSEToolMcpCreateService implements ToolMcpCreateService, ILogicHandler<AiAgentConfigTableVO.Module.ChatModel.ToolMcp, DynamicContext, List<ToolCallback>> {
    /**
     * 构建 SSE 工具回调。
     * TODO(重构): baseUri 用 indexOf("sse") 做字符串切割（substring(index-1) 去掉分隔符），URL 不含 "sse" 时
     * 才回退到 sseEndpoint，属于启发式解析；建议直接解析 URI 的 path，把 endpoint 作为显式配置。
     * TODO(重构): 每次 build 都新建 McpSyncClient 且不保存引用，连接/子线程无法关闭，配置热更新或重复装配会泄漏；
     * 建议集中缓存并在生命周期结束时 close。
     *
     * @param toolMcp 含 sse 端点与超时的配置
     * @return 远端 MCP 暴露的工具回调列表
     * @throws RuntimeException 连接或 initialize 失败时（MCP SDK 异常未被捕获）
     */
    @Override
    public List<ToolCallback> buildToolCallback(AiAgentConfigTableVO.Module.ChatModel.ToolMcp toolMcp) {
        AiAgentConfigTableVO.Module.ChatModel.ToolMcp.SSEServerParameters sse = toolMcp.getSse();
        // https://127.0.0.1:9999/sse?apikey=DElk89iu8Ehhnbu
        String originalBaseUri = sse.getBaseUri();
        String baseUri,sseEndpoint;

        int queryParamStartIndex = originalBaseUri.indexOf("sse");
        if (queryParamStartIndex != -1) {
            // 切掉 "sse..." 之前的分隔符，把 "sse?apikey=..." 整体当作 endpoint
            baseUri = originalBaseUri.substring(0, queryParamStartIndex - 1);
            sseEndpoint = originalBaseUri.substring(queryParamStartIndex - 1);
        } else {
            baseUri = originalBaseUri;
            sseEndpoint = sse.getSseEndpoint();
        }

        HttpClientSseClientTransport sseClientTransport = HttpClientSseClientTransport.builder(baseUri)
                .sseEndpoint(sseEndpoint)
                .build();
        McpSyncClient mcpSyncClient = McpClient.sync(sseClientTransport)
                .requestTimeout(Duration.ofSeconds(sse.getRequestTimeout()))
                .build();
        McpSchema.InitializeResult initialize = mcpSyncClient.initialize();
        log.info("远程see mcp工具初始化完成{}",initialize);
        return SyncMcpToolCallbackProvider.syncToolCallbacks(Collections.singletonList(mcpSyncClient));
    }

    /**
     * 责任链节点：配置了 sse 才处理，否则交给下一节点。
     *
     * @param requestParameter MCP 配置
     * @param dynamicContext 链路上下文（未使用）
     * @return 工具回调列表
     * @throws Exception 构建失败时抛出
     */
    @Override
    public List<ToolCallback> apply(AiAgentConfigTableVO.Module.ChatModel.ToolMcp requestParameter, DynamicContext dynamicContext) throws Exception {
        AiAgentConfigTableVO.Module.ChatModel.ToolMcp.SSEServerParameters sse = requestParameter.getSse();
        if (Objects.isNull(sse)) return next(requestParameter,dynamicContext);
        return stop(requestParameter,dynamicContext,buildToolCallback(requestParameter));
    }
}
