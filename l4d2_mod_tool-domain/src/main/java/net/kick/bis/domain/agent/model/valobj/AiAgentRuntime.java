package net.kick.bis.domain.agent.model.valobj;

/*
 * 文件职责：智能体运行态条目——装配结果 + 配置版本 + 运行状态。
 * 所属领域：agent。
 * 关键依赖：AiAgentRegisterVO、AiAgentRuntimeStatus。
 * 被谁调用：AgentRuntimeRegistry 保存；ChatService 读取；AiAgentConfigService 展示状态。
 * 数据来源/去向：内存对象，不落盘；配置每次成功保存后整体替换。
 * 结构说明：会话已全部持久化到 SQLite（SqliteSessionService），运行实例不再持有内存会话映射。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 运行中的智能体条目。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiAgentRuntime {

    /** 智能体 ID */
    private String agentId;

    /** 配置版本号（来自数据库） */
    private Integer revision;

    /** 装配结果（READY 时非空） */
    private AiAgentRegisterVO register;

    /** 运行状态 */
    private AiAgentRuntimeStatus status;

    /** 装配失败原因（FAILED 时有值；不得包含密钥） */
    private String error;

    /** 装配完成时间（epoch 毫秒） */
    private Long loadedAt;

    /** 创建 READY 运行条目 */
    public static AiAgentRuntime ready(AiAgentRegisterVO register, int revision) {
        return AiAgentRuntime.builder()
                .agentId(register.getAgentId())
                .revision(revision)
                .register(register)
                .status(AiAgentRuntimeStatus.READY)
                .loadedAt(System.currentTimeMillis())
                .build();
    }

    /** 创建 FAILED 运行条目（register 为空，仅用于展示错误与阻止会话） */
    public static AiAgentRuntime failed(String agentId, int revision, String error) {
        return AiAgentRuntime.builder()
                .agentId(agentId)
                .revision(revision)
                .status(AiAgentRuntimeStatus.FAILED)
                .error(error)
                .loadedAt(System.currentTimeMillis())
                .build();
    }
}