package net.kick.bis.domain.agent.service.armory.mcp.server.minidumpMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：Windows Minidump 解析结果的精简 MCP 视图：保留崩溃定位关键信息（系统信息、异常、崩溃线程、模块），
 *      省略内存区间明细与原始 stream 目录，模块列表截断并优先保留异常所在模块。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * Minidump 解析结果（精简视图）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpMinidumpResult {

    /** 被解析文件的文件名（不含目录） */
    private String fileName;
    /** 文件大小，单位：字节 */
    private long fileSize;
    /** 是否通过 MINIDUMP_HEADER 的 MDMP 签名校验；false 时其余字段基本为空 */
    private boolean valid;
    /** 签名文本，正常为 "MDMP" */
    private String signature;
    /** MINIDUMP_HEADER.Version 原始值（高 16 位版本号，低 16 位内部版本） */
    private long version;
    /** stream 目录条目数 */
    private int streamCount;
    /** 转储生成时间（本地时区 yyyy-MM-dd HH:mm:ss）；时间戳缺失时为 null */
    private String crashTime;

    /** 系统信息；该 stream 缺失或损坏时为 null */
    private SystemInfo system;
    /** 触发崩溃的异常信息；无异常流时为 null */
    private ExceptionInfo exception;
    /** 触发异常的线程详情；线程列表中找不到对应线程时为 null */
    private ThreadInfo crashThread;
    /** 线程总数 */
    private int threadCount;
    /** 模块总数 */
    private int moduleCount;
    /** 内存块数量（不返回各区间明细） */
    private long memoryRangeCount;
    /** 加载模块列表（最多 40 个，异常所在模块优先） */
    @Builder.Default
    private List<ModuleInfo> modules = new ArrayList<>();
    /** 模块列表是否被截断（moduleCount > 返回数量） */
    private boolean modulesTruncated;
    /** 解析过程中的非致命问题（中文描述）；全部正常时为空 */
    @Builder.Default
    private List<String> warnings = new ArrayList<>();

    /**
     * 系统信息摘要。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SystemInfo {
        /** 处理器架构可读名（x86 / x64 / ARM64 等） */
        private String architecture;
        /** 逻辑处理器数量 */
        private int numberOfProcessors;
        /** 系统版本串（major.minor.build） */
        private String osVersion;
    }

    /**
     * 崩溃异常摘要。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ExceptionInfo {
        /** 触发异常的线程 ID */
        private long threadId;
        /** 异常码十六进制串，如 0xC0000005 */
        private String code;
        /** 异常码可读名，如 ACCESS_VIOLATION；未知码时为十六进制串 */
        private String codeName;
        /** 异常发生地址（十六进制串） */
        private String address;
        /** 异常地址所属模块名（如 client.dll）；未匹配到时为 null */
        private String moduleName;
        /** 异常地址相对所属模块基址的偏移（十六进制串） */
        private String moduleOffset;
        /** 异常附加参数（十六进制串） */
        @Builder.Default
        private List<String> parameters = new ArrayList<>();
    }

    /**
     * 崩溃线程摘要。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ThreadInfo {
        /** 操作系统线程 ID */
        private long threadId;
        /** 挂起计数 */
        private long suspendCount;
        /** 线程优先级 */
        private long priority;
        /** 线程栈起始地址（十六进制串） */
        private String stackStart;
        /** 线程栈大小，单位：字节 */
        private long stackSize;
    }

    /**
     * 已加载模块摘要。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ModuleInfo {
        /** 模块名称/路径 */
        private String name;
        /** 模块文件版本；无版本资源时为 null */
        private String version;
        /** 模块加载基址（十六进制串） */
        private String baseAddress;
        /** 模块映像大小，单位：字节 */
        private long size;
    }
}