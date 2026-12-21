package net.kick.bis.domain.agent.service.config;

/*
 * 文件职责：智能体配置候选项服务——扫描容器中的本地 MCP 工具服务与 ADK 插件，供前端渲染可选项。
 * 所属领域：agent。
 * 关键依赖：ApplicationContext、Spring AI @Tool 注解、ADK BasePlugin。
 * 被谁调用：AiAgentConfigController（GET /api/v1/aiAgent/options）。
 * 数据来源/去向：只读 Spring Bean 类型元数据，不触发 Bean 初始化、不落盘。
 * 结构说明：只返回 bean 名 + 工具摘要；不返回 Bean 实例或任何密钥。
 */

import com.google.adk.plugins.BasePlugin;
import net.kick.bis.domain.agent.model.valobj.LocalMcpServiceInfo;
import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.ClassUtils;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * 智能体配置候选项服务。
 */
@Service
public class AiAgentOptionsService {

    @Autowired
    private ApplicationContext applicationContext;

    /**
     * 扫描所有 @Service Bean 上带 @Tool 的方法，按 Bean 分组返回。
     *
     * @return 本地 MCP 服务列表（按 Bean 名排序）
     */
    public List<LocalMcpServiceInfo> listLocalMcpServices() {
        String[] beanNames = applicationContext.getBeanNamesForAnnotation(Service.class);
        List<LocalMcpServiceInfo> result = new ArrayList<>();
        for (String beanName : beanNames) {
            Class<?> type = applicationContext.getType(beanName);
            if (type == null) {
                continue;
            }
            Class<?> targetClass = ClassUtils.getUserClass(type);
            McpServiceMeta meta = AnnotatedElementUtils.findMergedAnnotation(targetClass, McpServiceMeta.class);
            String displayName = meta != null && meta.name() != null && !meta.name().isBlank()
                    ? meta.name() : beanName;
            String summary = meta == null || meta.summary() == null ? "" : meta.summary();
            List<LocalMcpServiceInfo.ToolInfo> tools = new ArrayList<>();
            ReflectionUtils.doWithMethods(targetClass, method -> {
                Tool tool = AnnotatedElementUtils.findMergedAnnotation(method, Tool.class);
                if (tool == null) {
                    return;
                }
                String toolName = tool.name() != null && !tool.name().isBlank() ? tool.name() : method.getName();
                tools.add(LocalMcpServiceInfo.ToolInfo.builder()
                        .name(toolName)
                        .description(tool.description())
                        .build());
            });
            if (tools.isEmpty()) {
                continue;
            }
            tools.sort(Comparator.comparing(LocalMcpServiceInfo.ToolInfo::getName,
                    Comparator.nullsLast(String::compareTo)));
            result.add(LocalMcpServiceInfo.builder()
                    .name(beanName)
                    .displayName(displayName)
                    .summary(summary)
                    .tools(tools)
                    .build());
        }
        result.sort(Comparator.comparing(LocalMcpServiceInfo::getName));
        return result;
    }

    /**
     * 列出容器中的 ADK 插件 Bean 名称。
     *
     * @return 插件 Bean 名（按字母排序）
     */
    public List<String> listPluginNames() {
        return Arrays.stream(applicationContext.getBeanNamesForType(BasePlugin.class))
                .sorted()
                .toList();
    }
}