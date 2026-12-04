package net.kick.bis.domain.agent.model.entity;

/*
 * 文件职责：智能体装配链的入参命令对象，仅包裹一份智能体配置表。
 * 所属领域：agent（AI 装配骨架，默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：AiAgentConfigTableVO。
 * 被谁调用：ArmoryService.acceptArmoryAgents 构造后交给 DefaultArmoryFactory 的策略链。
 * 数据来源/去向：来自 application.yml 绑定的 AiAgentConfigProperties.tables；不落盘。
 * 结构说明：纯数据载体，Lombok 生成 builder/getter。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;

/**
 * 装配命令实体
 *
 * <p>职责边界：只承载“要装配哪个智能体”的配置引用，不含装配行为。
 * <p>生命周期：每次装配由 ArmoryService 新建，随一次策略链调用结束而丢弃。
 * <p>线程安全：否（可变 POJO），但每次调用独立实例，链内顺序执行。
 * <p>可变状态：字段可写，实际使用中只读。
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ArmoryCommandEntity {

    /**
     * 智能体配置信息
     */
    private AiAgentConfigTableVO aiAgentConfigTableVO;
}
