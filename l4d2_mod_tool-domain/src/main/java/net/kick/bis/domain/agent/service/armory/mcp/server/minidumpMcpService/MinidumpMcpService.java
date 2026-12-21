package net.kick.bis.domain.agent.service.armory.mcp.server.minidumpMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IMinidumpService（Windows Minidump 崩溃转储解析）包装成 AI 可调用的只读 @Tool 方法。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 minidumpMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.minidumpMcpService.converter.MinidumpMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.minidumpMcpService.valobj.McpMinidumpResult;
import net.kick.bis.domain.minidump.model.valobj.MinidumpResult;
import net.kick.bis.domain.minidump.service.IMinidumpService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.io.IOException;

/**
 * 崩溃转储解析类本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "崩溃分析", summary = "解析游戏崩溃转储，辅助定位崩溃原因")
@Service
@RequiredArgsConstructor
public class MinidumpMcpService {

    private final IMinidumpService minidumpService;

    /**
     * 解析本地 minidump 文件。
     *
     * @param path .mdmp / .dmp 文件的绝对路径
     * @return 精简后的解析结果
     */
    @Tool(name = "parseMinidump",
            description = "解析本机 Windows 崩溃转储文件（.mdmp / .dmp），只读不修改文件。返回：文件信息与崩溃时间、系统架构与版本、"
                    + "崩溃异常（异常码如 0xC0000005 ACCESS_VIOLATION、发生地址、所属模块名与模块内偏移、附加参数）、触发异常的线程信息、"
                    + "加载模块列表（异常模块优先，最多 40 个，带版本号与基址）及解析警告。"
                    + "用于分析游戏崩溃原因（如定位某个 client.dll / 第三方模块偏移）。path 必须是用户提供的本机绝对路径，"
                    + "不要自行猜测路径；仅支持 .mdmp / .dmp 且文件不超过 2GB。")
    public McpMinidumpResult parseMinidump(
            @ToolParam(description = "崩溃转储文件的绝对路径（.mdmp 或 .dmp），由用户提供，例如 C:\\Users\\xxx\\Left 4 Dead 2\\left4dead2\\left4dead2_xxx.mdmp")
            String path) {
        if (path == null || path.isBlank()) {
            throw new IllegalArgumentException("转储文件路径不能为空");
        }
        String trimmed = path.trim();
        MinidumpResult result;
        try {
            result = minidumpService.parse(trimmed);
        } catch (IOException e) {
            String message = e.getMessage() == null || e.getMessage().isBlank()
                    ? e.getClass().getSimpleName() : e.getMessage();
            throw new IllegalStateException("读取或解析转储文件失败：" + message, e);
        }
        log.info("[Tool] parseMinidump path={}, valid={}, exception={}", trimmed,
                result == null ? null : result.isValid(),
                result == null || result.getException() == null ? null : result.getException().getCodeName());
        return MinidumpMcpConverter.toMcpResult(result);
    }
}