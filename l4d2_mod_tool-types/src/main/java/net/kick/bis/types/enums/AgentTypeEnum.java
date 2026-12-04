package net.kick.bis.types.enums;

/*
 * 层次：通用类型层（l4d2_mod_tool-types）—— 枚举。
 * 职责：定义智能体工作流的三种编排方式（循环/串行/并行），并提供 type 字符串到枚举的转换。
 * 使用方：domain 的 AgentWorkflowNode（按配置 type 选择编排节点）、DefaultArmoryFactory（装配时持有该枚举）。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 智能体执行方式枚举，描述循环、串行、并行三种编排类型，
 * 供智能体构建时根据配置选择对应的编排节点。
 */
@Getter
@AllArgsConstructor
public enum AgentTypeEnum {
    /** 循环执行：node 为 Spring AI Alibaba 的 loopAgentNode，对应 workflow 配置 type=loop */
    Loop("循环执行","loop","loopAgentNode"),
    /** 串行执行：node 为 sequentialAgentNode，对应 workflow 配置 type=sequential */
    Sequential("串行执行","sequential","sequentialAgentNode"),
    /** 并行执行：node 为 parallelAgentNode，对应 workflow 配置 type=parallel */
    Parallel("并行执行","parallel","parallelAgentNode");

    /** 中文名称，仅用于展示/日志 */
    private String name;
    /** 配置中的类型标识（loop / sequential / parallel），与 yml 中 agent workflow 的 type 字段对应 */
    private String type;
    /** 对应的智能体编排节点 Bean 名，AgentWorkflowNode 据此从容器取节点 */
    private String node;

    /**
     * 按配置中的 type 字符串查找枚举，忽略大小写。
     *
     * @param type 配置值（loop / sequential / parallel），可为 null
     * @return 匹配的枚举；type 为 null 或无匹配时返回 null（调用方需自行处理）
     */
    public static AgentTypeEnum fromType(String type) {
        if (type == null) {
            return null;
        }
        for (AgentTypeEnum value : values()) {
            if (value.getType().equalsIgnoreCase(type)) {
                return value;
            }
        }
        return null;
    }
}
