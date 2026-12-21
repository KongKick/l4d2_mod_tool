package net.kick.bis.domain.agent.model.valobj;

/**
 * 智能体运行态状态。
 */
public enum AiAgentRuntimeStatus {

    /** 装配成功，可接受会话 */
    READY,

    /** 最近一次装配失败，不可接受新会话 */
    FAILED
}