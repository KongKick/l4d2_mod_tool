package net.kick.bis.domain.agent.model.valobj;

/*
 * 文件职责：装配结果登记对象——智能体标识 + 可执行的 InMemoryRunner。
 * 所属领域：agent（AI 装配骨架，默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：ADK 的 com.google.adk.runner.InMemoryRunner（具体实现直接暴露在领域 VO 上）。
 * 被谁调用：RunnerNode 构建后通过 SpringUtil 以 agentId 为 bean 名注册；
 *           DefaultArmoryFactory.getAiAgentRegisterVO / ChatService 再按 agentId 取回。
 * 数据来源/去向：不落盘，仅存活于 Spring 容器（动态注册的 Bean）。
 * 结构说明：注册键值对象，字段不可变（@Getter + Builder，无 setter）。
 */

import com.google.adk.runner.InMemoryRunner;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * ai智能体注册键值对象
 *
 * <p>职责边界：作为“agentId → 运行器”的登记值，不封装运行逻辑。
 * <p>生命周期：装配完成后由 RunnerNode 动态注册进容器，随应用进程存活。
 * <p>线程安全：字段只读（Builder 构建），发布后安全；但所持 InMemoryRunner 的会话状态由其内部管理。
 * <p>可变状态：无 setter；runner 内部会持有会话/运行状态。
 */
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AiAgentRegisterVO {

    /**
     * 智能体名称
     */
    private String appName;

    /**
     * 智能体ID
     */
    private String agentId;

    /**
     * 智能体名称
     */
    private String agentName;

    /**
     * 智能体描述
     */
    private String agentDesc;

    // TODO(重构): 领域层 VO 直接持有 ADK 具体实现 InMemoryRunner，domain 与框架强耦合，
    // ChatService 也直接调用 runner.runAsync/sessionService；建议抽象 AgentRunner 端口，由基础设施层适配 ADK。
    /**
     * 智能体执行对象
     */
    private InMemoryRunner runner;

}
