package net.kick.bis.domain.agent.model.valobj;

/*
 * 文件职责：装配结果登记对象——智能体标识 + 可执行的 ADK Runner。
 * 所属领域：agent（AI 装配骨架，默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：ADK 的 com.google.adk.runner.Runner（RunnerNode 装配时注入 SqliteSessionService，会话落 SQLite）。
 * 被谁调用：RunnerNode 构建后通过 SpringUtil 以 agentId 为 bean 名注册；
 *           DefaultArmoryFactory.getAiAgentRegisterVO / ChatService 再按 agentId 取回。
 * 数据来源/去向：不落盘，仅存活于 Spring 容器（动态注册的 Bean）。
 * 结构说明：注册键值对象，字段不可变（@Getter + Builder，无 setter）。
 */

import com.google.adk.runner.Runner;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * ai智能体注册键值对象
 *
 * <p>职责边界：作为“agentId → 运行器”的登记值，不封装运行逻辑。
 * <p>生命周期：装配完成后由 RunnerNode 动态注册进容器，随应用进程存活。
 * <p>线程安全：字段只读（Builder 构建），发布后安全；会话存储由 SqliteSessionService 统一管理（线程安全由实现保证）。
 * <p>可变状态：无 setter；runner 内部持有运行期插件等无状态组件。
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

    /**
     * 智能体执行对象
     */
    private Runner runner;

}
