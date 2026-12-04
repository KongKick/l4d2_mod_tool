package net.kick.bis.domain.agent.service.armory.mcp.client;

/*
 * 文件职责：MCP 工具创建端口——把一种 MCP 配置转成 Spring AI 的 ToolCallback 列表。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：Spring AI 的 ToolCallback。
 * 被谁调用：各实现同时实现 wrench 的 ILogicHandler，供 DefaultMcpClientFactory 组装责任链后由 ChatModelNode 调用。
 * 数据来源/去向：配置中的 MCP 参数 → 建立到 MCP 服务端的连接 → 工具回调挂到 ChatOptions。
 * 结构说明：接口方法只负责构建；“是否命中当前配置”由实现类 apply 判断。
 */

import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import org.springframework.ai.tool.ToolCallback;

import java.util.List;

/**
 * MCP 工具创建服务接口：把一种 MCP 配置转换为 Spring AI 的 ToolCallback 列表
 *
 * <p>职责边界：只定义“造工具”的能力，不负责链路路由。
 * <p>生命周期：实现为 Spring 单例。
 */
public interface ToolMcpCreateService {

    /**
     * 构建 MCP 工具回调。
     *
     * @param toolMcp 单个 MCP 配置（sse/stdio/local/streamableHttp 四选一）
     * @return 该 MCP 暴露的工具回调列表
     * @throws net.kick.bis.types.exception.AppException 未命中任何类型时由兜底实现抛出
     * 副作用：可能发起网络连接或启动本地子进程（取决于配置类型）。
     */
    List<ToolCallback> buildToolCallback(AiAgentConfigTableVO.Module.ChatModel.ToolMcp toolMcp);
}
