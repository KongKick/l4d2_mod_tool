package net.kick.bis.api.dto;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 智能体配置 API 模型（与领域配置结构同构，但不依赖 domain 模块）。
 *
 * <p>对外详情中的 apiKey 恒为 null；保存时 key 通过 AiAgentConfigSaveRequestDTO.apiKey 单独传入。
 */
@Data
public class AiAgentConfigDTO {

    /** 是否启用 */
    private Boolean isEnabled = true;

    /** 应用名称（ADK appName） */
    private String appName;

    /** 智能体元信息 */
    private Agent agent;

    /** 模块配置 */
    private Module module;

    @Data
    public static class Agent {
        /** 智能体 ID */
        private String agentId;
        /** 展示名称 */
        private String agentName;
        /** 描述 */
        private String agentDesc;
    }

    @Data
    public static class Module {
        /** 模型接口配置 */
        private AiApi aiApi;
        /** 会话模型配置 */
        private ChatModel chatModel;
        /** 子智能体集合 */
        private List<Agent> agents;
        /** 工作流集合 */
        private List<AgentWorkflow> agentWorkflows;
        /** 运行器配置 */
        private Runner runner;

        @Data
        public static class Runner {
            private String agentName;
            private List<String> pluginNameList;
        }

        @Data
        public static class AiApi {
            /** 引用的模型配置主表 ID；null 表示手动填写模式 */
            private Long modelProviderId;
            private String baseUrl;
            /** 对外恒为 null */
            private String apiKey;
            private String completionsPath;
            private String embeddingsPath;
        }

        @Data
        public static class ChatModel {
            private String model;
            private List<ToolMcp> toolMcpList;
            private List<Skill> skillList;

            @Data
            public static class Skill {
                private String type = "directory";
                private String path;
            }

            @Data
            public static class ToolMcp {
                private SSEServerParameters sse;
                private StdioServerParameters stdio;
                private LocalParameters local;
                private StreamableHTTPServerParameters streamableHttp;

                @Data
                public static class StreamableHTTPServerParameters {
                    private String name;
                    private String baseUri;
                    private String headers;
                    private Integer requestTimeout = 3000;
                }

                @Data
                public static class SSEServerParameters {
                    private String name;
                    private String baseUri;
                    private String sseEndpoint;
                    private Integer requestTimeout = 3000;
                }

                @Data
                public static class StdioServerParameters {
                    private String name;
                    private ServerParameters serverParameters;
                    private Integer requestTimeout = 3000;

                    @Data
                    public static class ServerParameters {
                        private String commend;
                        private List<String> args;
                        private Map<String, String> env;
                    }
                }

                @Data
                public static class LocalParameters {
                    private String name;
                }
            }
        }

        @Data
        public static class Agent {
            private String name;
            private String instruction;
            private String description;
            private String outputKey;
            /**
             * 该子智能体的提示词是否隐藏（来自 YAML 或继承隐藏来源）。
             * 为 true 时详情中的 instruction 只返回脱敏占位，保存时由服务端按原提示词回填；新增子智能体为 false。
             */
            private Boolean promptHidden;
        }

        @Data
        public static class AgentWorkflow {
            private String type;
            private String name;
            private String description;
            private Integer maxIterations = 3;
            private List<String> subAgents;
            /**
             * 工作流内部显式连线；为空表示旧配置按 subAgents 顺序隐式完整连接
             */
            private List<AgentWorkflowConnection> connections;
        }

        @Data
        public static class AgentWorkflowConnection {
            /**
             * 上游子节点名称；null 表示工作流入口
             */
            private String from;
            private String to;
        }
    }
}