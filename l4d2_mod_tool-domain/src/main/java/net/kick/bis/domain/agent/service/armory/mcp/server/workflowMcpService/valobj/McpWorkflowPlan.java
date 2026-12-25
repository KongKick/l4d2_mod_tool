package net.kick.bis.domain.agent.service.armory.mcp.server.workflowMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— applyMyWorkflow 工具的入参。
 * 职责：承载 AI 生成的完整工作流编排方案（子智能体 + 工作流 + 入口）。
 * 说明：agents / workflows 是覆盖式全量列表；嵌套字段均标 @ToolParam 方便 Spring AI 生成 JSON Schema。
 */

import lombok.Data;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;

/**
 * AI 工作流编排方案（AI 工具入参）。
 */
@Data
public class McpWorkflowPlan {

    @ToolParam(description = "完整子智能体列表（覆盖式，至少一个）。每个子智能体需提供 name（英文标识，唯一）；"
            + "已有同名子智能体可省略 instruction/description/outputKey 以沿用原值；新增子智能体必须提供 instruction")
    private List<AgentSpec> agents;

    @ToolParam(required = false, description = "完整工作流列表（覆盖式），可为空表示单智能体模式。"
            + "按声明顺序依次构建，每个工作流的 subAgents 只能引用已声明的子智能体或排在前面的工作流（支持嵌套编排）")
    private List<WorkflowSpec> workflows;

    @ToolParam(required = false, description = "入口节点名称（必须是某个子智能体或工作流名称）。"
            + "省略时沿用当前入口（若仍存在），否则取最后一个工作流，再否则取第一个子智能体")
    private String entry;

    @ToolParam(required = false, description = "当前配置版本号（取自 getMyWorkflow 返回的 revision），用于乐观锁防止并发覆盖")
    private Integer expectedRevision;

    /**
     * 子智能体定义。
     */
    @Data
    public static class AgentSpec {

        @ToolParam(description = "子智能体名称（英文标识，唯一；建议使用字母、数字、下划线，例如 ResearchAgent）")
        private String name;

        @ToolParam(required = false, description = "子智能体职责描述，帮助入口智能体理解何时委派以及用户查看配置；省略时已有同名节点沿用原值")
        private String description;

        @ToolParam(required = false, description = "系统提示词。新增子智能体必填；已有同名子智能体省略表示沿用原提示词，传入非空表示替换")
        private String instruction;

        @ToolParam(required = false, description = "输出键（可选）：该子智能体输出写入 ADK 会话 state 的键名，后续子智能体可在提示词中用 {键名} 引用")
        private String outputKey;
    }

    /**
     * 工作流定义。
     */
    @Data
    public static class WorkflowSpec {

        @ToolParam(description = "工作流类型：sequential（按 subAgents 顺序依次执行）、parallel（所有子节点并行执行）、loop（按 subAgents 循环执行，直到达到 maxIterations 或子节点主动结束）")
        private String type;

        @ToolParam(description = "工作流名称（唯一，不能与子智能体重名；建议英文标识，例如 ResearchFlow）")
        private String name;

        @ToolParam(required = false, description = "工作流用途说明，例如“先并行调研再汇总”")
        private String description;

        @ToolParam(required = false, description = "最大执行步数，范围 1~20，默认 3；loop 类型用于限制循环次数，其他类型保留默认即可")
        private Integer maxIterations;

        @ToolParam(description = "有序子节点名称列表：按顺序引用子智能体名称或排在本工作流之前的工作流名称；循环/并行工作流同样按此列表执行")
        private List<String> subAgents;
    }
}