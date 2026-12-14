package net.kick.bis.domain.agent.service.armory.mcp.client.impl;

/*
 * 文件职责：Streamable HTTP 型 MCP 创建服务——以流式 HTTP 连接远端 MCP 并转换为工具回调。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：MCP SDK（HttpClientStreamableHttpTransport）、Spring AI SyncMcpToolCallbackProvider。
 * 被谁调用：DefaultMcpClientFactory 责任链（@Order(400)），由 ChatModelNode 触发。
 * 数据来源/去向：配置 streamableHttp.baseUri/headers → 远端 MCP 服务 → 工具回调。
 * 结构说明：失败时降级为空列表（不抛出），是本链中唯一“软失败”的节点。
 */

import com.alibaba.fastjson.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.client.transport.customizer.McpSyncHttpClientRequestCustomizer;
import io.modelcontextprotocol.spec.McpSchema;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.service.armory.mcp.client.ToolMcpCreateService;
import net.kick.bis.types.common.Constants;
import net.kick.bis.types.common.StrConstants;
import net.kick.bis.wrench.structure.link.multiple.DynamicContext;
import net.kick.bis.wrench.structure.link.multiple.handler.ILogicHandler;
import org.springframework.ai.mcp.SyncMcpToolCallbackProvider;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.*;

@Slf4j
@Service
/**
 * Streamable HTTP MCP 创建服务：以可流式 HTTP 方式连接远端 MCP 服务
 *
 * <p>职责边界：只处理 streamableHttp 配置分支。
 * <p>生命周期：Spring 单例，排序值 400（链尾附近的远端类型）。
 * <p>线程安全：无状态字段；构建出的客户端未保存。
 * <p>可变状态：无。
 */
@Order(400)
public class StreamableHTTPToolMcpCreateService implements ToolMcpCreateService, ILogicHandler<AiAgentConfigTableVO.Module.ChatModel.ToolMcp, DynamicContext, List<ToolCallback>> {
    /**
     * 构建 Streamable HTTP 工具回调。
     * TODO(重构): 整段构建被 catch(Exception) 包住并返回 List.of()，连接失败与“该 MCP 没有工具”无法区分，
     * 装配层会静默缺少工具；建议区分可降级异常与配置错误，至少把失败状态回传给装配结果。
     *
     * @param toolMcp 含完整 baseUri、headers、超时的配置
     * @return 远端工具回调列表；构建失败时返回空列表
     * 副作用：发起远端 HTTP 连接。
     */
    @Override
    public List<ToolCallback> buildToolCallback(AiAgentConfigTableVO.Module.ChatModel.ToolMcp toolMcp) {
        AiAgentConfigTableVO.Module.ChatModel.ToolMcp.StreamableHTTPServerParameters streamableHttp = toolMcp.getStreamableHttp();
        String fullUrl = streamableHttp.getBaseUri(); // 完整地址已包含 /mcp，无需再拼接 endpoint
        URI fulluri = URI.create(fullUrl);
        String baseUrl = fulluri.getScheme() + "://" + fulluri.getAuthority(); // 协议+主机+端口
        String endpointPath = fulluri.getPath();                           // 路径部分
        String headersJson = streamableHttp.getHeaders();
        long timeoutMs = streamableHttp.getRequestTimeout();

        try {
            // 1. 解析请求头配置
            Map<String, String> headerMap = new HashMap<>();
            if (headersJson != null && !headersJson.isBlank()) {
                // TODO(重构): split(":") 只取 [0]/[1]：值里含冒号（如某些 Bearer/UUID 组合）会被截断，
                // 缺少冒号时还会数组越界；建议按第一个冒号切分并校验。
                String[] split = headersJson.split(StrConstants.COLON);
                headerMap.put(split[0],split[1]);
            }

            // 2. 强制补全 Accept 头，否则阿里云百炼会返回 406
            headerMap.putIfAbsent("Accept", "application/json, text/event-stream");

            // 3. 构建 Transport（builder 直接接收 baseUrl 字符串，不要传 URI）
            HttpClientStreamableHttpTransport transport = HttpClientStreamableHttpTransport
                    .builder(baseUrl)
                    .endpoint(endpointPath)// 传入 String 类型的 baseUrl
                    .httpRequestCustomizer((requestBuilder, method, uri, body, ctx) -> {
                        // 遍历注入配置中的自定义 Header（如 Authorization）
                        headerMap.forEach(requestBuilder::header);
                    })
                    .build();

            // 4. 构建 McpSyncClient
            McpSyncClient mcpSyncClient = McpClient.sync(transport)
                    .requestTimeout(Duration.ofMillis(timeoutMs))
                    .build();

            // 5. 初始化并获取工具回调
            McpSchema.InitializeResult initializeResult = mcpSyncClient.initialize();
            log.info("StreamableHTTP MCP初始化完成，serverInfo:{}", initializeResult.serverInfo());

            return SyncMcpToolCallbackProvider.syncToolCallbacks(Collections.singletonList(mcpSyncClient));

        } catch (Exception e) {
            log.error("StreamableHTTP MCP构建ToolCallback异常，baseUri:{}", fullUrl, e);
            return List.of();
        }
    }

    /**
     * 责任链节点：配置了 streamableHttp 才处理，否则交给下一节点。
     *
     * @param requestParameter MCP 配置
     * @param dynamicContext 链路上下文（未使用）
     * @return 工具回调列表
     * @throws Exception 构建失败时抛出
     */
    @Override
    public List<ToolCallback> apply(AiAgentConfigTableVO.Module.ChatModel.ToolMcp requestParameter, DynamicContext dynamicContext) throws Exception {
        AiAgentConfigTableVO.Module.ChatModel.ToolMcp.StreamableHTTPServerParameters streamableHttp = requestParameter.getStreamableHttp();
        if (Objects.isNull(streamableHttp)){
            return next(requestParameter,dynamicContext);
        }
        return stop(requestParameter,dynamicContext,buildToolCallback(requestParameter));
    }
}
