package net.kick.bis.domain.agent.service;

/*
 * 文件职责：智能体装配服务端口——把配置转换为可运行实例。
 * 所属领域：agent。
 * 关键依赖：AiAgentConfigTableVO、AiAgentRegisterVO。
 * 被谁调用：AiAgentConfigService / 启动引导。
 * 数据来源/去向：配置对象 → 装配链 → AiAgentRegisterVO；不再向 Spring 容器注册。
 */

import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.model.valobj.AiAgentRegisterVO;

import java.util.List;

/**
 * 智能体装配服务接口。
 */
public interface IArmoryService {

    /**
     * 装配单个智能体配置（AI 接口 → 会话模型 → 智能体 → 工作流 → 运行器）。
     *
     * @param aiAgentConfigTableVO 智能体配置
     * @return 装配结果
     * @throws Exception 装配失败时抛出
     * 副作用：创建 ADK Agent/Runner（注入 SqliteSessionService），并可能初始化 MCP/技能资源。
     */
    AiAgentRegisterVO assembleAgent(AiAgentConfigTableVO aiAgentConfigTableVO) throws Exception;

    /**
     * 批量装配。
     *
     * @param aiAgentConfigTableVOS 待装配配置列表
     * @return 装配结果列表
     * @throws Exception 任一配置装配失败时抛出
     * 副作用：同 {@link #assembleAgent(AiAgentConfigTableVO)}。
     */
    List<AiAgentRegisterVO> acceptArmoryAgents(List<AiAgentConfigTableVO> aiAgentConfigTableVOS) throws Exception;
}
