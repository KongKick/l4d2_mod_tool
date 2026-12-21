package net.kick.bis.domain.agent.service.runtime;

/*
 * 文件职责：智能体运行态注册表——显式保存 agentId → 运行实例，替代动态 Spring Bean 注册。
 * 所属领域：agent。
 * 关键依赖：AiAgentRuntime、AiAgentRuntimeStatus。
 * 被谁调用：AiAgentConfigService（写入/替换/移除）、ChatService（读取可用运行实例）、状态查询接口。
 * 数据来源/去向：内存 ConcurrentHashMap；不落盘。
 * 结构说明：只在同一进程内有效；替换以整条运行实例为粒度，旧实例上已开始的请求继续持有旧引用。
 */

import net.kick.bis.domain.agent.model.valobj.AiAgentRuntime;
import net.kick.bis.domain.agent.model.valobj.AiAgentRuntimeStatus;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 智能体运行态注册表。
 */
@Component
public class AgentRuntimeRegistry {

    private final Map<String, AiAgentRuntime> runtimes = new ConcurrentHashMap<>();

    /**
     * 放入/替换一条运行态。
     *
     * @param runtime 运行条目，agentId 必填
     */
    public void put(AiAgentRuntime runtime) {
        if (runtime == null || runtime.getAgentId() == null || runtime.getAgentId().isBlank()) {
            throw new IllegalArgumentException("运行态缺少 agentId");
        }
        runtimes.put(runtime.getAgentId(), runtime);
    }

    /**
     * 按 agentId 取运行态（可能为 READY 或 FAILED）。
     *
     * @param agentId 智能体 ID
     * @return 运行态；未加载时返回 null
     */
    public AiAgentRuntime get(String agentId) {
        return agentId == null ? null : runtimes.get(agentId);
    }

    /**
     * 取处于 READY 状态的运行态。
     *
     * @param agentId 智能体 ID
     * @return 可用运行态；未加载或装配失败时返回 null
     */
    public AiAgentRuntime getReady(String agentId) {
        AiAgentRuntime runtime = get(agentId);
        if (runtime == null || runtime.getStatus() != AiAgentRuntimeStatus.READY || runtime.getRegister() == null) {
            return null;
        }
        return runtime;
    }

    /**
     * 移除指定智能体的运行态（禁用时调用）。
     *
     * @param agentId 智能体 ID
     * @return 被移除的运行态；不存在时返回 null
     */
    public AiAgentRuntime remove(String agentId) {
        return agentId == null ? null : runtimes.remove(agentId);
    }

    /**
     * 查询全部 READY 运行态，按 agentId 排序。
     *
     * @return 可用运行态列表
     */
    public List<AiAgentRuntime> listReady() {
        return runtimes.values().stream()
                .filter(runtime -> runtime.getStatus() == AiAgentRuntimeStatus.READY && runtime.getRegister() != null)
                .sorted(Comparator.comparing(AiAgentRuntime::getAgentId))
                .toList();
    }

    /**
     * 查询全部运行态（含 FAILED），按 agentId 排序。
     *
     * @return 运行态列表
     */
    public List<AiAgentRuntime> listAll() {
        return runtimes.values().stream()
                .sorted(Comparator.comparing(AiAgentRuntime::getAgentId))
                .toList();
    }
}