package net.kick.bis.domain.agent.model.valobj;

/*
 * 文件职责：智能体配置表模型——应用信息、智能体元数据、以及模块级配置（模型 API、会话模型、子智能体、工作流、运行器）。
 * 所属领域：agent（AI 装配骨架，默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：无（纯 POJO，Lombok @Data）。
 * 被谁调用：AiAgentAutoConfigProperties 负责绑定 application.yml 的 ai.agent.config.tables；
 *           装配链各节点（AiApiNode/ChatModelNode/AgentNode/AgentWorkflowNode/RunnerNode）读取；
 *           ChatService.queryAiAgentConfigList 直接返回给前端。
 * 数据来源/去向：配置文件（test-agent.yml 等）→ 本 VO → 装配为 ADK Agent / InMemoryRunner。
 * 结构说明：一个 VO 同时承载“配置输入”和“对外展示”，装配链与展示层共用同一模型。
 */

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 智能体配置表：应用信息、智能体元数据与模块配置（AI 接口、会话模型、工作流、运行器）
 *
 * <p>职责边界：只描述配置结构，不含装配行为；节点顺序与条件由各 Node 的 get() 决定。
 * <p>生命周期：Spring Boot 配置绑定阶段创建，之后被装配链只读消费（生命周期长于单次装配）。
 * <p>线程安全：否（可变 POJO）。装配时通过 DynamicContext 的游标消费 workflows，不修改本对象。
 * <p>可变状态：字段可写；配置绑定后约定不修改。
 */
@Data
public class AiAgentConfigTableVO {

    /**
     * 是否装配这个agent
     */
    private Boolean isEnabled = true;

    /**
     * 应用名称
     */
    private String appName;

    /**
     * 智能体信息
     */
    private Agent agent;

    /**
     * 智能体模块配置
     */
    private Module module;

    @Data
    public static class Agent{

        /**
         * 智能体id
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

    }

    @Data
    public static class Module{

        /**
         * ai模型api配置
         */
        private AiApi aiApi;

        /**
         * ai会话模型配置
         */
        private ChatModel chatModel;

        /**
         * 子智能体集合 配置
         */
        private List<Agent> agents;

        /**
         * 智能体工作方式 配置
         */
        private List<AgentWorkflow> agentWorkflows;

        /**
         * ai 模型运行时上下环境
         */
        private Runner runner;

        @Data
        public static class Runner {
            private String agentName;
            private List<String> pluginNameList;
        }

        @Data
        public static class AiApi{
            /**
             * 引用的模型配置主表 ID；null 表示手动填写模式
             */
            private Long modelProviderId;

            /**
             * ai模型访问地址
             */
            private String baseUrl;

            /**
             * 访问密钥
             */
            private String apiKey;

            /**
             *
             */
            private String completionsPath;

            /**
             *
             */
            private String embeddingsPath;
        }

        @Data
        public static class ChatModel{

            /**
             * 模型
             */
            private String model;

            /**
             * 模型工具集合
             */
            private List<ToolMcp> toolMcpList;

            /**
             * 技能集合
             */
            private List<Skill> skillList;

            @Data
            public static class Skill{

                /**
                 * 类型；directory（用户配置的，映射进来的）、resource（放到工程下的）
                 */
                private String type = "directory";

                /**
                 * 路径
                 */
                private String path;
            }

            @Data
            public static class ToolMcp{

                /**
                 * 远程mcp工具配置
                 */
                private SSEServerParameters sse;

                /**
                 * 标准本地系统mcp工具配置
                 */
                private StdioServerParameters stdio;

                /**
                 * java原生工具配置
                 */
                private LocalParameters local;

                /**
                 * 远程mcp工具配置新范式
                 */
                private StreamableHTTPServerParameters streamableHttp;

                @Data
                public static class StreamableHTTPServerParameters{
                    /**
                     * 名称
                     */
                    private String name;

                    /**
                     * 调用地址
                     */
                    private String baseUri;

                    /**
                     * 头参数一般用户校验key
                     */
                    private String headers;

                    /**
                     * 请求超时
                     */
                    private Integer requestTimeout = 3000;
                }

                @Data
                public static class SSEServerParameters{

                    /**
                     * 名称
                     */
                    private String name;

                    /**
                     * 调用地址
                     */
                    private String baseUri;

                    /**
                     * 类似于密钥key
                     */
                    private String sseEndpoint;

                    /**
                     * 请求超时
                     */
                    private Integer requestTimeout = 3000;
                }

                @Data
                public static class StdioServerParameters{

                    /**
                     * 名称
                     */
                    private String name;

                    /**
                     * 本地调用参数
                     */
                    private ServerParameters serverParameters;

                    /**
                     * 请求超时
                     */
                    private Integer requestTimeout = 3000;

                    @Data
                    public static class ServerParameters{

                        /**
                         * 命令
                         */
                        private String commend;

                        /**
                         * 参数集合
                         */
                        private List<String> args;

                        /**
                         * 环境变量参数
                         */
                        private Map<String, String> env;
                    }
                }

                @Data
                public static class LocalParameters{
                    private String name;
                }
            }
        }

        @Data
        public static class Agent{

            /**
             * 智能体名称 必须英文 当成id一样
             */
            private String name;

            /**
             * 智能体系统提示词
             */
            private String instruction;

            /**
             * 智能体描述
             */
            private String description;

            /**
             * 当前只能输出内容的关键字 方便后续调用
             */
            private String outputKey;

            /**
             * 提示词是否对前端隐藏（YAML 或继承自隐藏来源）：数据库仍保存真实提示词，返回详情时仅替换为脱敏占位
             */
            private Boolean promptHidden;
        }

        @Data
        public static class AgentWorkflow{

            /**
             * 类型loop、parallel、sequential adk自带的基础智能体
             */
            private String type;

            /**
             * 名称
             */
            private String name;

            /**
             * 描述
             */
            private String description;

            /**
             * 最大步数
             */
            private Integer maxIterations = 3;

            /**
             * 子智能体
             */
            private List<String> subAgents;

            /**
             * 工作流内部显式连线；为空表示旧配置按 subAgents 顺序隐式完整连接
             */
            private List<AgentWorkflowConnection> connections;
        }

        @Data
        public static class AgentWorkflowConnection{

            /**
             * 上游子节点名称；null 表示工作流入口
             */
            private String from;

            /**
             * 下游子节点名称
             */
            private String to;
        }
    }
}
