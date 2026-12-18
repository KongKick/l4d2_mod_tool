package net.kick.bis.domain.agent.service.armory.mcp.server.minidumpMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：MinidumpResult 转为精简的 McpMinidumpResult：只保留崩溃定位关键字段，
 *      模块列表最多 40 个且异常所在模块排首位，省略内存区间明细与原始 stream 目录。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.minidumpMcpService.valobj.McpMinidumpResult;
import net.kick.bis.domain.minidump.model.valobj.MinidumpResult;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Minidump 解析结果 → MCP 精简视图。
 */
public final class MinidumpMcpConverter {

    /** 返回的模块数量上限 */
    private static final int MAX_MODULES = 40;

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private MinidumpMcpConverter() {
    }

    public static McpMinidumpResult toMcpResult(MinidumpResult source) {
        if (source == null) {
            return McpMinidumpResult.builder().build();
        }
        MinidumpResult.ExceptionInfo exception = source.getException();
        String crashModuleBase = exception == null ? null : baseName(exception.getModuleName());

        List<MinidumpResult.ModuleInfo> allModules = source.getModules() == null ? List.of() : source.getModules();
        List<McpMinidumpResult.ModuleInfo> matched = new ArrayList<>();
        List<McpMinidumpResult.ModuleInfo> others = new ArrayList<>();
        for (MinidumpResult.ModuleInfo module : allModules) {
            if (module == null) {
                continue;
            }
            McpMinidumpResult.ModuleInfo item = McpMinidumpResult.ModuleInfo.builder()
                    .name(module.getName())
                    .version(module.getVersion())
                    .baseAddress(hex(module.getBaseAddress()))
                    .size(module.getSize())
                    .build();
            if (crashModuleBase != null && crashModuleBase.equalsIgnoreCase(baseName(module.getName()))) {
                matched.add(item);
            } else {
                others.add(item);
            }
        }
        List<McpMinidumpResult.ModuleInfo> modules = new ArrayList<>();
        matched.forEach(item -> {
            if (modules.size() < MAX_MODULES) {
                modules.add(item);
            }
        });
        others.forEach(item -> {
            if (modules.size() < MAX_MODULES) {
                modules.add(item);
            }
        });

        McpMinidumpResult.SystemInfo system = null;
        if (source.getSystem() != null) {
            MinidumpResult.SystemInfo info = source.getSystem();
            system = McpMinidumpResult.SystemInfo.builder()
                    .architecture(info.getArchitecture())
                    .numberOfProcessors(info.getNumberOfProcessors())
                    .osVersion(info.getOsVersion())
                    .build();
        }

        McpMinidumpResult.ExceptionInfo exceptionView = null;
        if (exception != null) {
            List<String> parameters = new ArrayList<>();
            if (exception.getParameters() != null) {
                exception.getParameters().forEach(value -> parameters.add(hex(value)));
            }
            exceptionView = McpMinidumpResult.ExceptionInfo.builder()
                    .threadId(exception.getThreadId())
                    .code(hex(exception.getCode()))
                    .codeName(exception.getCodeName())
                    .address(hex(exception.getAddress()))
                    .moduleName(exception.getModuleName())
                    .moduleOffset(hex(exception.getModuleOffset()))
                    .parameters(parameters)
                    .build();
        }

        List<MinidumpResult.ThreadInfo> allThreads = source.getThreads() == null ? List.of() : source.getThreads();
        McpMinidumpResult.ThreadInfo crashThread = null;
        if (exception != null) {
            for (MinidumpResult.ThreadInfo thread : allThreads) {
                if (thread != null && thread.getThreadId() == exception.getThreadId()) {
                    crashThread = McpMinidumpResult.ThreadInfo.builder()
                            .threadId(thread.getThreadId())
                            .suspendCount(thread.getSuspendCount())
                            .priority(thread.getPriority())
                            .stackStart(hex(thread.getStackStart()))
                            .stackSize(thread.getStackSize())
                            .build();
                    break;
                }
            }
        }

        long memoryRangeCount = source.getMemoryRanges() == null ? 0 : source.getMemoryRanges().size();
        List<String> warnings = source.getWarnings() == null ? new ArrayList<>() : new ArrayList<>(source.getWarnings());

        return McpMinidumpResult.builder()
                .fileName(source.getFileName())
                .fileSize(source.getFileSize())
                .valid(source.isValid())
                .signature(source.getSignature())
                .version(source.getVersion())
                .streamCount(source.getStreamCount())
                .crashTime(formatTime(source.getTimeDateStamp()))
                .system(system)
                .exception(exceptionView)
                .crashThread(crashThread)
                .threadCount(allThreads.size())
                .moduleCount(allModules.size())
                .memoryRangeCount(memoryRangeCount)
                .modules(modules)
                .modulesTruncated(allModules.size() > modules.size())
                .warnings(warnings)
                .build();
    }

    private static String formatTime(long epochSeconds) {
        if (epochSeconds <= 0) {
            return null;
        }
        return Instant.ofEpochSecond(epochSeconds).atZone(ZoneId.systemDefault()).format(TIME_FORMATTER);
    }

    private static String hex(long value) {
        return String.format(Locale.ROOT, "0x%X", value);
    }

    /** 取路径最后一段（兼容 Windows 反斜杠与正斜杠） */
    private static String baseName(String path) {
        if (path == null) {
            return null;
        }
        int slash = Math.max(path.lastIndexOf('\\'), path.lastIndexOf('/'));
        return slash >= 0 ? path.substring(slash + 1) : path;
    }
}