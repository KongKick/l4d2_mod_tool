package net.kick.bis.domain.agent.service;

/*
 * 文件职责：智能体装配服务端口——接收配置表批量装配并注册。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false，配置关闭时不会被调用）。
 * 关键依赖：AiAgentConfigTableVO。
 * 被谁调用：app 模块 AiAgentAutoConfig（@ConditionalOnProperty enabled=true 时才存在）。
 * 数据来源/去向：来自配置文件；结果注册进 Spring 容器（不落盘）。
 * 结构说明：接口与实现（armory.ArmoryService）分处不同包，实现依赖策略链工厂。
 */

import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;

import java.util.List;

/**
 * 智能体装配服务接口：把配置表中的智能体逐个装配并注册，供会话服务按 id 取用
 *
 * <p>职责边界：只做“装配编排”，具体步骤由实现内的策略链完成。
 * <p>生命周期：实现的 Spring 单例 Bean。
 * <p>线程安全：实现预期在启动阶段单次调用。
 */
public interface IArmoryService {
    /**
     * 装配智能体（逐个走策略链：AI 接口 → 会话模型 → 智能体 → 工作流 → 运行器）。
     *
     * @param aiAgentConfigTableVOS 待装配的配置表列表
     * @throws Exception 任一配置装配失败时抛出（链内 ExceptionNodeHandler 直接抛 RuntimeException）
     * 副作用：向 Spring 容器动态注册以 agentId 命名的 AiAgentRegisterVO Bean。
     */
    void acceptArmoryAgents(List<AiAgentConfigTableVO> aiAgentConfigTableVOS) throws Exception;
}
