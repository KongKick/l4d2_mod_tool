package net.kick.bis.domain.agent.service.toolbackup;

/*
 * 文件职责：Spring AI ToolCallback 装饰器——在写工具执行前做文件写前快照，执行后回填状态。
 * 所属领域：agent。
 * 关键依赖：ToolCallback、ToolContext、ToolFileBackupService。
 * 被谁调用：ChatModelNode 装配时包裹每个 MCP/技能 ToolCallback；Spring AI OpenAiChatModel 执行工具时调用本装饰器。
 * 数据流：ToolContext(turnId/sessionId) → ToolFileBackupService.prepare → delegate.call →
 *        ToolFileBackupService.complete（异常也回填）→ 原样返回结果或抛出原异常。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.toolbackup.ToolFileBackupService.ToolCallBackup;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;
import org.springframework.util.StringUtils;

import java.util.Map;

/**
 * 写工具文件备份拦截器：不改变工具协议，只在外围增加写前快照/写后回填。
 *
 * <p>如果 ToolContext 中没有 turnId/sessionId（例如非聊天链路直接调用模型），
 * 则跳过备份并原样转发，避免破坏无会话上下文的调用。
 */
@Slf4j
public class FileBackupToolCallback implements ToolCallback {

    private final ToolCallback delegate;
    private final ToolFileBackupService backupService;

    public FileBackupToolCallback(ToolCallback delegate, ToolFileBackupService backupService) {
        this.delegate = delegate;
        this.backupService = backupService;
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return delegate.getToolDefinition();
    }

    @Override
    public ToolMetadata getToolMetadata() {
        return delegate.getToolMetadata();
    }

    @Override
    public String call(String toolInput) {
        return delegate.call(toolInput);
    }

    @Override
    public String call(String toolInput, ToolContext toolContext) {
        String toolName = toolName();
        Map<String, Object> context = toolContext == null ? null : toolContext.getContext();
        String sessionId = contextValue(context, ToolBackupContextKeys.TOOL_CONTEXT_SESSION_ID);
        String turnId = contextValue(context, ToolBackupContextKeys.TOOL_CONTEXT_TURN_ID);
        if (!StringUtils.hasText(sessionId) || !StringUtils.hasText(turnId)) {
            log.debug("[ToolBackup] 缺少轮次上下文，跳过文件备份 tool={}", toolName);
            return delegate.call(toolInput, toolContext);
        }

        ToolCallBackup handle;
        try {
            handle = backupService.prepare(sessionId, turnId, toolName, toolInput);
        } catch (RuntimeException e) {
            // fail-closed：备份准备失败时拒绝执行写工具，避免用户文件在不可回滚的情况下被修改
            log.warn("[ToolBackup] 写前备份失败，拒绝执行工具 tool={} turnId={} error={}",
                    toolName, turnId, e.getMessage());
            throw e;
        }
        if (handle == null || handle.isNoop()) {
            // 不可逆清理工具：不阻断执行，成功后登记 unsupported 标记，回滚时显式告警
            boolean unsupported = backupService.isIrreversibleUnsupported(toolName);
            String result = delegate.call(toolInput, toolContext);
            if (unsupported) {
                try {
                    backupService.recordUnsupportedEffect(sessionId, turnId, toolName, toolInput);
                } catch (Exception e) {
                    log.warn("[ToolBackup] 登记不可逆工具记录失败 tool={} turnId={} error={}", toolName, turnId, e.getMessage());
                }
            }
            return result;
        }
        try {
            String result = delegate.call(toolInput, toolContext);
            backupService.complete(handle, null);
            return result;
        } catch (RuntimeException | Error e) {
            backupService.complete(handle, e);
            throw e;
        }
    }

    private String toolName() {
        try {
            return delegate.getToolDefinition() == null ? "" : delegate.getToolDefinition().name();
        } catch (Exception e) {
            return "";
        }
    }

    private static String contextValue(Map<String, Object> context, String key) {
        if (context == null) {
            return null;
        }
        Object value = context.get(key);
        return value == null ? null : String.valueOf(value);
    }
}