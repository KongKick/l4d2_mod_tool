package net.kick.bis.domain.agent.service.armory.mcp.server;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 文件职责：示例本地工具——用 @Tool 注解把方法暴露为可被模型调用的工具。
 * 所属领域：agent（默认未启用：ai.agent.config.enabled=false）。
 * 关键依赖：Spring AI 的 @Tool/Jackson 注解。
 * 被谁调用：local 型 MCP 配置按 Bean 名称引用（LocalToolMcpCreateService 通过 SpringUtil 取 ToolCallbackProvider）。
 * 数据来源/去向：模型工具调用入参 → 本方法 → 转换结果。
 * 结构说明：演示用途，无状态。
 */

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.stereotype.Service;

/**
 * 示例本地 MCP 工具：演示以 @Tool 注解把方法暴露为可调用工具
 *
 * <p>职责边界：仅示例，无业务含义。
 * <p>生命周期：Spring 单例（@Service）。
 * <p>线程安全：无状态，可并发调用。
 * <p>可变状态：无。
 */
@Slf4j
@McpServiceMeta(name = "测试工具", summary = "示例内置 MCP 工具，仅用于调试测试")
@Service
public class MyTestMcpService {

    /**
     * 把入参单词转为大写。
     *
     * @param request 含英文单词的请求
     * @return 含大写结果的响应
     * 副作用：无。
     */
    @Tool(description = "小写字母转换为大写字母")
    public XxxResponse toUpperCase(XxxRequest request) {
        XxxResponse xxxResponse = new XxxResponse();
        xxxResponse.setContent(request.getWord().toUpperCase());
        return xxxResponse;
    }

    /**
     * 工具入参：单个英文单词。
     */
    @Data
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class XxxRequest {
        @JsonProperty(required = true, value = "word")
        @JsonPropertyDescription("英文单词，字符串，字母。例如: good,xiaofuge")
        private String word;
    }

    /**
     * 工具出参：转换结果。
     */
    @Data
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class XxxResponse {
        @JsonProperty(required = true, value = "content")
        @JsonPropertyDescription("单词转换结果")
        private String content;
    }
}
