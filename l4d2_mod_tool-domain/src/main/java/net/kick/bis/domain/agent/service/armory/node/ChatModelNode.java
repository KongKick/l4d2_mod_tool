package net.kick.bis.domain.agent.service.armory.node;

/*
 * 文件职责：会话模型节点——构建带 MCP 工具与技能的 OpenAiChatModel，并交给 AgentNode。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：Spring AI（OpenAiChatModel/OpenAiChatOptions/ToolCallback）、
 *           DefaultMcpClientFactory（MCP 责任链）、DefaultSkillCreateFactory（技能责任链）。
 * 被谁调用：AiApiNode.get 指定为下一跳。
 * 数据来源/去向：配置 module.chatModel + 上一步的 OpenAiApi → ChatModel 存入 DynamicContext。
 * 结构说明：本节点是装配链中副作用最重的一环（建连接、拉技能），并含一段与 mcp.client.impl 重复的私有实现。
 */

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.adk.utils.CollectionUtils;
import com.google.common.collect.Lists;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientSseClientTransport;
import io.modelcontextprotocol.client.transport.ServerParameters;
import io.modelcontextprotocol.client.transport.StdioClientTransport;
import io.modelcontextprotocol.json.jackson.JacksonMcpJsonMapper;
import io.modelcontextprotocol.spec.McpSchema;
import net.kick.bis.domain.agent.model.entity.ArmoryCommandEntity;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRegisterVO;
import net.kick.bis.domain.agent.service.armory.AbstractArmorySupport;
import net.kick.bis.domain.agent.service.armory.factory.DefaultArmoryFactory;
import net.kick.bis.domain.agent.service.armory.factory.DefaultArmoryFactory.DynamicContext;
import net.kick.bis.domain.agent.service.armory.mcp.client.factory.DefaultMcpClientFactory;
import net.kick.bis.domain.agent.service.armory.skill.factory.DefaultSkillCreateFactory;
import net.kick.bis.domain.agent.service.optimize.MergedSkillsToolCallback;
import net.kick.bis.domain.agent.service.toolbackup.FileBackupToolCallback;
import net.kick.bis.domain.agent.service.toolbackup.ToolFileBackupService;
import net.kick.bis.wrench.structure.tree.StrategyHandler;
import org.springframework.ai.mcp.SyncMcpToolCallbackProvider;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 会话模型节点：构建带 MCP 工具回调与技能的 ChatModel，随后装配具体 Agent
 *
 * <p>职责边界：汇总工具与技能到 ChatOptions，再交给 Spring AI 的具体模型实现。
 * <p>生命周期：Spring 单例（@Service）。
 * <p>线程安全：字段只读；但所依赖的 MCP/技能链为单例链，重复装配会重复建连。
 * <p>可变状态：无自有状态，产物写入本次 DynamicContext。
 */
@Service
public class ChatModelNode extends AbstractArmorySupport{

    @Autowired
    private AgentNode agentNode;

    @Autowired
    private DefaultMcpClientFactory defaultMcpClientFactory;

    @Autowired
    private DefaultSkillCreateFactory defaultSkillCreateFactory;

    @Autowired
    private ToolFileBackupService toolFileBackupService;

    /**
     * @param requestParameter 装配命令（未使用）
     * @param dynamicContext 装配上下文（未使用）
     * @return 下一跳节点 AgentNode
     */
    @Override
    public StrategyHandler<ArmoryCommandEntity, DynamicContext, AiAgentRegisterVO> get(
            ArmoryCommandEntity requestParameter, DynamicContext dynamicContext) throws Exception {
        return agentNode;
    }

    /**
     * 构建 ChatModel：依次收集 MCP 工具回调、技能回调，写入 OpenAiChatOptions 后创建模型。
     *
     * @param requestParameter 装配命令
     * @param dynamicContext 装配上下文（读取 openAiApi，写入 chatModel）
     * @return 下一跳执行结果
     * @throws Exception 下游节点异常
     * 副作用：建立 MCP 连接（联网/拉起子进程）、读取 classpath 或磁盘上的技能目录。
     */
    @Override
    protected AiAgentRegisterVO doApply(ArmoryCommandEntity requestParameter, DynamicContext dynamicContext)
            throws Exception {

        AiAgentConfigTableVO aiAgentConfigTableVO = requestParameter.getAiAgentConfigTableVO();
        AiAgentConfigTableVO.Module module = aiAgentConfigTableVO.getModule();

        //获取ai模型配置
        AiAgentConfigTableVO.Module.ChatModel chatModel = module.getChatModel();

        OpenAiChatOptions openAiChatOptions = OpenAiChatOptions.builder().model(chatModel.getModel()).build();
        List<ToolCallback> toolCallbacks = new ArrayList<>();
        List<AiAgentConfigTableVO.Module.ChatModel.ToolMcp> toolMcpList = chatModel.getToolMcpList();
        if (!CollectionUtils.isNullOrEmpty(toolMcpList)){
            // 注意：每条 MCP 配置都 new 一个独立 DynamicContext，链路内的上下文不共享；当前 handler 均无状态，暂不影响结果
            toolMcpList.forEach(toolMcp -> {
                try {
                    toolCallbacks.addAll(defaultMcpClientFactory.getLogicLink().apply(toolMcp, new net.kick.bis.wrench.structure.link.multiple.DynamicContext()));
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
        }

        List<AiAgentConfigTableVO.Module.ChatModel.Skill> skillList = chatModel.getSkillList();
        if (!CollectionUtils.isNullOrEmpty(skillList)){
            List<ToolCallback> skillCallbacks = new ArrayList<>();
            skillList.forEach(skill -> {
                try {
                    skillCallbacks.addAll(defaultSkillCreateFactory.getLogicLink().apply(skill,new net.kick.bis.wrench.structure.link.multiple.DynamicContext()));
                }catch (Exception e){
                    throw new RuntimeException(e);
                }
            });
            toolCallbacks.add(new MergedSkillsToolCallback(skillCallbacks));
        }
        // 统一设置工具回调：tool-mcp-list 为空但 skill-list 非空时也不会 NPE
        if (!toolCallbacks.isEmpty()) {
            // 包一层文件写前备份装饰器：白名单写工具执行前自动做快照，只读/未登记工具直接透传
            List<ToolCallback> wrappedCallbacks = new ArrayList<>(toolCallbacks.size());
            for (ToolCallback callback : toolCallbacks) {
                wrappedCallbacks.add(callback instanceof FileBackupToolCallback
                        ? callback
                        : new FileBackupToolCallback(callback, toolFileBackupService));
            }
            openAiChatOptions.setToolCallbacks(wrappedCallbacks);
        }

        OpenAiChatModel openAiChatModel = OpenAiChatModel.builder()
                .openAiApi(dynamicContext.getOpenAiApi())
                .defaultOptions(openAiChatOptions)
                .build();
        dynamicContext.setChatModel(openAiChatModel);
        return router(requestParameter,dynamicContext);
    }

    /**
     * 旧版 MCP 客户端构建实现：同时处理 stdio 与 sse 分支。
     *
     * TODO(重构): 本方法与 mcp.client.impl 下的 StdioToolMcpCreateService / SSEToolMcpCreateService
     * 是重复实现，且当前 buildToolCallback 流程已改走 DefaultMcpClientFactory，此方法已无调用方（死代码）；
     * 建议删除或合并到责任链实现中，避免两处协议逻辑漂移。
     *
     * @param toolMcp MCP 配置
     * @return 已初始化的 McpSyncClient（调用方需负责关闭）
     * @throws RuntimeException sse 与 stdio 均为空时
     * 副作用：联网或启动子进程。
     */
    private McpSyncClient createMcpAsyncClient(AiAgentConfigTableVO.Module.ChatModel.ToolMcp toolMcp){
        AiAgentConfigTableVO.Module.ChatModel.ToolMcp.StdioServerParameters stdio = toolMcp.getStdio();
        AiAgentConfigTableVO.Module.ChatModel.ToolMcp.SSEServerParameters sse = toolMcp.getSse();
        if (Objects.nonNull(stdio)){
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
            return mcpSyncClient;
        }

        if (Objects.nonNull(sse)){
            // https://127.0.0.1:9999/sse?apikey=DElk89iu8Ehhnbu
            String originalBaseUri = sse.getBaseUri();
            String baseUri,sseEndpoint;

            int queryParamStartIndex = originalBaseUri.indexOf("sse");
            if (queryParamStartIndex != -1) {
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
            return mcpSyncClient;
        }
        throw new RuntimeException("mcp工具 sse 或 stdio 为空!");
    }

}
