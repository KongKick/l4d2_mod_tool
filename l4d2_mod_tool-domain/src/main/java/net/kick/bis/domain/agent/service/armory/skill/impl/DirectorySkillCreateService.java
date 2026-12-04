package net.kick.bis.domain.agent.service.armory.skill.impl;

/*
 * 文件职责：directory 型技能创建服务——从用户配置文件系统中指定的目录加载技能。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：springaicommunity 的 SkillsTool、AppException。
 * 被谁调用：DefaultSkillCreateFactory 责任链（排序值 2），由 ChatModelNode 触发。
 * 数据来源/去向：配置 skill.path（磁盘目录）→ SkillsTool → 工具回调。
 * 结构说明：无状态 Spring 单例；路径合法性只做非空校验。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.model.valobj.AiAgentConfigTableVO;
import net.kick.bis.domain.agent.service.armory.skill.SkillCreateService;
import net.kick.bis.types.enums.ResponseCode;
import net.kick.bis.types.exception.AppException;
import net.kick.bis.wrench.structure.link.multiple.DynamicContext;
import net.kick.bis.wrench.structure.link.multiple.handler.ILogicHandler;
import org.apache.commons.lang3.StringUtils;
import org.springaicommunity.agent.tools.SkillsTool;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

@Slf4j
@Service
/**
 * 目录技能创建服务：从用户指定的文件系统目录加载技能
 *
 * <p>职责边界：只处理 type=directory。
 * <p>生命周期：Spring 单例，排序值 2。
 * <p>线程安全：无状态。
 * <p>可变状态：无。
 */
@Order(2)
public class DirectorySkillCreateService implements SkillCreateService, ILogicHandler<AiAgentConfigTableVO.Module.ChatModel.Skill, DynamicContext, List<ToolCallback>> {
    /**
     * 以磁盘目录构建技能工具。
     *
     * @param skill 含 path 的技能配置
     * @return 单个技能工具回调
     * @throws AppException 路径为空时（PARAM_IS_NULL）
     * 副作用：读取指定目录下的技能文件。
     */
    @Override
    public List<ToolCallback> buildToolCallback(AiAgentConfigTableVO.Module.ChatModel.Skill skill) {
        String path = skill.getPath();
        if(StringUtils.isBlank(path)){
            throw new AppException(ResponseCode.PARAM_IS_NULL, "skill技能配置路径为空");
        }
        ToolCallback toolCallback = SkillsTool.builder()
                .addSkillsDirectory(path)
                .build();
        log.info("用户路径Skill装配完成，路径{}",path);
        return Collections.singletonList(toolCallback);
    }

    /**
     * 责任链节点：type=directory 才处理，否则交给下一节点。
     *
     * @param requestParameter 技能配置
     * @param dynamicContext 链路上下文（未使用）
     * @return 工具回调列表
     * @throws Exception 构建失败时抛出
     */
    @Override
    public List<ToolCallback> apply(AiAgentConfigTableVO.Module.ChatModel.Skill requestParameter, DynamicContext dynamicContext) throws Exception {
        String type = requestParameter.getType();

        // TODO(重构): 技能类型以字符串硬编码（"directory"），与 VO 默认值、"resource" 分支各自散落，
        // 没有枚举约束；建议改为枚举字段，避免拼写/大小写不一致导致静默落到兜底分支。
        if (StringUtils.isBlank(type)||!"directory".equals(type)){
            return next(requestParameter,dynamicContext);
        }
        return stop(requestParameter,dynamicContext,buildToolCallback(requestParameter));
    }
}
