package net.kick.bis.domain.agent.service.armory.factory;

/*
 * 文件职责：装配链工厂——给出链入口、按 agentId 取回已注册运行器，并定义链尾/异常处理器与共享动态上下文。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：RootNode（链入口）、ADK BaseAgent、Spring AI 的 OpenAiApi/ChatModel、SpringUtil（静态取 Bean）。
 * 被谁调用：ArmoryService（装配）、ChatService（按 agentId 取 AiAgentRegisterVO）。
 * 数据来源/去向：不落盘；装配结果以 Spring Bean 形式保存在容器中。
 * 结构说明：策略树框架的“工厂 + 上下文”角色，节点顺序实际分散在各 Node.get() 中。
 */

import com.google.adk.agents.BaseAgent;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.domain.agent.model.entity.ArmoryCommandEntity;
import net.kick.bis.domain.agent.model.valobj.AiAgentRegisterVO;
import net.kick.bis.domain.agent.service.armory.node.RootNode;
import net.kick.bis.types.enums.AgentTypeEnum;
import net.kick.bis.utils.SpringUtil;
import net.kick.bis.wrench.structure.tree.StrategyHandler;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 装配工厂：提供装配策略链入口，并按 agentId 从容器取出已注册的智能体；
 * 同时定义链表的默认结束/异常处理器与装配过程共享的动态上下文
 *
 * <p>职责边界：持有链入口引用、提供注册对象查询；不参与具体装配步骤。
 * <p>生命周期：Spring 单例（@Service）；两个静态 handler 常驻。
 * <p>线程安全：字段只读；DynamicContext 每次装配独立创建，不跨线程共享。
 * <p>可变状态：无（DynamicContext 内的集合按次装配变化）。
 */
@Service
public class DefaultArmoryFactory {

    @Autowired
    private RootNode rootNode;

    public static final StrategyHandler<ArmoryCommandEntity, DynamicContext, AiAgentRegisterVO> defaultNodeHandler = new DefaultNodeHandler<>();

    public static final StrategyHandler<ArmoryCommandEntity, DynamicContext, AiAgentRegisterVO> exceptionNodeHandler = new ExceptionNodeHandler<>();

    /**
     * 返回装配策略链的入口节点。
     * TODO(重构): 节点顺序被硬编码分散在各节点 get() 中（RootNode→AiApiNode→ChatModelNode→AgentNode
     * →AgentWorkflowNode→{Loop/Parallel/Sequential}AgentNode→RunnerNode），改链要改多个类；
     * 建议集中编排（显式 next 注册/有向图），便于阅读与增删节点。
     *
     * @return 链入口 RootNode（实际下一跳由各节点 get() 决定）
     */
    public StrategyHandler<ArmoryCommandEntity, DynamicContext, AiAgentRegisterVO> armoryStrategyHandler() {
        return rootNode;
    }

    /**
     * 按 agentId 从 Spring 容器取出装配好的智能体注册对象。
     * TODO(重构): 通过静态 SpringUtil 隐式取 Bean，装配结果依赖“bean 名=agentId”的命名约定，
     * 编译期不可见且难以单测；建议改为注入 ApplicationContext 或显式注册表 Map。
     *
     * @param agentId 智能体 id（即动态注册时的 bean 名称）
     * @return 已注册的运行器包装对象
     * @throws org.springframework.beans.BeansException Bean 不存在或类型不符时抛出（未捕获）
     */
    public AiAgentRegisterVO getAiAgentRegisterVO(String agentId){
        return SpringUtil.getBean(agentId,AiAgentRegisterVO.class);
    }

    /**
     * 默认结束节点：返回 null 表示装配流程正常结束。
     */
    public static class DefaultNodeHandler<T,D,R> implements StrategyHandler<T,D,R> {

        /**
         * @param requestParameter 装配命令（未使用）
         * @param dynamicContext 动态上下文（未使用）
         * @return 恒为 null
         */
        @Override
        public R apply(T requestParameter, D dynamicContext) throws Exception {
            return null;
        }
    }

    /**
     * 异常节点：路由到此处说明配置或流程异常，直接抛错结束。
     */
    public static class ExceptionNodeHandler<T,D,R> implements StrategyHandler<T,D,R> {

        /**
         * @param requestParameter 装配命令（未使用）
         * @param dynamicContext 动态上下文（未使用）
         * @return 不会返回
         * @throws RuntimeException 恒抛出“未知错误结束节点”
         */
        @Override
        public R apply(T requestParameter, D dynamicContext) throws Exception {
            throw new RuntimeException("未知错误结束节点");
        }
    }

    /**
     * 装配过程共享的动态上下文：承载 AI 接口/会话模型、已装配 Agent 组、待处理工作流队列与游标数据。
     *
     * <p>生命周期：每次装配迭代新建，随一次链式调用结束丢弃。
     * <p>线程安全：否（HashMap/LinkedList 非线程安全），但链内串行访问。
     * <p>可变状态：agentGroup/agentWorkflows 在装配过程中持续变化；lastAgent 表示当前最新产物。
     */
    @Data
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class DynamicContext{

        private OpenAiApi openAiApi;

        private ChatModel chatModel;

        private Map<String, BaseAgent> agentGroup = new HashMap<>();

        private Queue<AgentWorkflow> agentWorkflows = new LinkedList<>();

        private BaseAgent lastAgent;

        private Map<String,Object> dataObjects = new HashMap<>();

        /**
         * 存入任意装配中间产物（如 workflowCursor 游标）。
         *
         * @param key 键
         * @param value 值
         */
        public <T> void setValue(String key, T value) {
            dataObjects.put(key, value);
        }

        /**
         * 取出装配中间产物。
         *
         * @param key 键
         * @param <T> 期望类型（调用方保证，存在 ClassCastException 风险）
         * @return 值；不存在时返回 null
         */
        public <T> T getValue(String key) {
            return (T) dataObjects.get(key);
        }

        /**
         * 已展开的工作流配置（子智能体已解析为 BaseAgent 实例）。
         */
        @Data
        @Builder
        @AllArgsConstructor
        @NoArgsConstructor
        public static class AgentWorkflow{
            /**
             * 类型loop、parallel、sequential adk自带的基础智能体
             */
            private AgentTypeEnum type;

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
             * @Builder.Default:Lombok @Builder 不会应用字段初始化器,缺少该注解时 builder 构建出的值为 null
             */
            @Builder.Default
            private Integer maxIterations = 3;

            /**
             * 子智能体
             */
            private Queue<BaseAgent> subAgents;
        }

    }
}
