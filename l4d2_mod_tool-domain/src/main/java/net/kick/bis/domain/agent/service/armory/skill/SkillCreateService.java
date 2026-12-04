package net.kick.bis.domain.agent.service.armory.skill;

/*
 * 文件职责：技能创建端口——把一种技能配置转成 Spring AI 的 ToolCallback 列表。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：Spring AI ToolCallback。
 * 被谁调用：实现同时是 ILogicHandler，由 DefaultSkillCreateFactory 组链后供 ChatModelNode 调用。
 * 数据来源/去向：配置 classpath 资源或磁盘目录 → SkillsTool → 工具回调。
 * 结构说明：接口只负责构建，类型路由由实现 apply 判断。
 */

import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import org.springframework.ai.tool.ToolCallback;

import java.util.List;

/**
 * 技能创建服务接口：把一种技能配置转换为 Spring AI 的 ToolCallback 列表
 *
 * <p>职责边界：只定义“造技能工具”的能力。
 * <p>生命周期：实现为 Spring 单例。
 */
public interface SkillCreateService {

    /**
     * 构建技能工具回调。
     *
     * @param skill 技能配置（type + path）
     * @return 技能工具回调列表
     * @throws net.kick.bis.types.exception.AppException 路径为空或类型未命中时
     * 副作用：从 classpath 或磁盘读取技能目录。
     */
    List<ToolCallback> buildToolCallback(AiAgentConfigTableVO.Module.ChatModel.Skill skill);
}
