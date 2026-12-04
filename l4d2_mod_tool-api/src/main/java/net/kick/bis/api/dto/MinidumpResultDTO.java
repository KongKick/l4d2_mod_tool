package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO（含嵌套结构体）。
 * 职责：承载“解析崩溃转储”接口的响应数据，对应 POST /api/v1/tools/minidump/parse 的 Response.data。
 * 使用方：trigger 层 MinidumpController#parse（由 domain.minidump.service.MinidumpService#parse 直接按 MINIDUMP_HEADER / stream 目录手工解析）。
 * 说明：字段命名与 Windows MINIDUMP 结构字段一一对应，非业务实体，无持久化。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * Windows Minidump（.mdmp / .dmp）解析结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MinidumpResultDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 被解析文件的文件名（不含目录） */
    private String fileName;
    /** 文件大小，单位：字节 */
    private long fileSize;
    /** 是否通过 MINIDUMP_HEADER 签名校验（签名应为 "MDMP"）；false 时其余字段基本为空 */
    private boolean valid;
    /** 签名文本，固定为 "MDMP"（对应 MINIDUMP_SIGNATURE 0x504D444D） */
    private String signature;
    /** MINIDUMP_HEADER.Version 原始值（高 16 位为版本号，低 16 位为内部版本），非可读版本串 */
    private long version;
    /** stream 目录中的条目数，单位：个 */
    private int streamCount;
    /** 转储生成时间，单位：Unix 秒（MINIDUMP_HEADER.TimeDateStamp） */
    private long timeDateStamp;

    /** SystemInfoStream 解析结果；该 stream 损坏/缺失时为 null，并在 warnings 中记录 */
    private SystemInfo system;
    /** ExceptionStream 解析结果；无异常流时为 null */
    private ExceptionInfo exception;
    /** ThreadListStream 解析结果；缺失时为空列表 */
    private List<ThreadInfo> threads;
    /** ModuleListStream 解析结果；缺失时为空列表 */
    private List<ModuleInfo> modules;
    /** MemoryListStream / Memory64ListStream 解析结果（内存块区间）；缺失时为空列表 */
    private List<MemoryRange> memoryRanges;
    /** stream 目录的原始条目列表（类型、名称、大小、偏移）；始终填充，便于排查未知 stream */
    private List<RawStream> rawStreams;
    /** 解析过程中的非致命问题（中文描述，如某个 stream 越界/损坏）；全部正常时为空列表 */
    private List<String> warnings;

    /**
     * MINIDUMP_SYSTEM_INFO 解析结果。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SystemInfo implements Serializable {
        private static final long serialVersionUID = 1L;
        /** 处理器架构原始值（IMAGE_FILE_MACHINE_*，如 0x8664 表示 x64），与 architecture 配合使用 */
        private int processorArchitecture;
        /** 处理器架构可读名（如 x86 / x64 / ARM64），由 processorArchitecture 转换而来 */
        private String architecture;
        /** 逻辑处理器数量，单位：个 */
        private int numberOfProcessors;
        /** 操作系统主版本号，如 Windows 10 为 10 */
        private int majorVersion;
        /** 操作系统次版本号，如 Windows 10 为 0 */
        private int minorVersion;
        /** 操作系统内部构建号（build number） */
        private int buildNumber;
        /** 平台 ID（VER_PLATFORM_WIN32_NT = 2） */
        private int platformId;
        /** 拼接后的系统版本串（major.minor.build），便于展示 */
        private String osVersion;
    }

    /**
     * MINIDUMP_EXCEPTION_STREAM 解析结果，描述触发崩溃的异常。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ExceptionInfo implements Serializable {
        private static final long serialVersionUID = 1L;
        /** 触发异常的线程 ID（与 ThreadInfo#threadId 对应） */
        private long threadId;
        /** 异常码原始值（NTSTATUS / EXCEPTION_CODE，如 0xC0000005 访问违例） */
        private long code;
        /** 异常码可读名（如 ACCESS_VIOLATION），未知码时为十六进制串 */
        private String codeName;
        /** 异常标志位（EXCEPTION_FLAGS） */
        private long flags;
        /** 异常发生地址（虚拟地址） */
        private long address;
        /** 异常地址所属模块名（如 client.dll）；无法匹配任何模块时为 null */
        private String moduleName;
        /** 异常地址相对所属模块基址的偏移，单位：字节；未匹配到模块时为 0 */
        private long moduleOffset;
        /** 异常附加参数（最多 15 个 ULONG_PTR，具体含义随异常码变化） */
        private List<Long> parameters;
    }

    /**
     * MINIDUMP_THREAD 解析结果。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ThreadInfo implements Serializable {
        private static final long serialVersionUID = 1L;
        /** 操作系统线程 ID */
        private long threadId;
        /** 挂起计数（SuspendCount），>0 表示线程被挂起 */
        private long suspendCount;
        /** 线程优先级类（PriorityClass） */
        private long priorityClass;
        /** 线程优先级（Priority） */
        private long priority;
        /** 线程环境块地址（TEB） */
        private long teb;
        /** 线程栈起始地址 */
        private long stackStart;
        /** 线程栈大小，单位：字节 */
        private long stackSize;
    }

    /**
     * MINIDUMP_MODULE 解析结果（进程加载的模块）。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ModuleInfo implements Serializable {
        private static final long serialVersionUID = 1L;
        /** 模块加载基址（虚拟地址） */
        private long baseAddress;
        /** 模块映像大小，单位：字节 */
        private long size;
        /** 模块 PE 时间戳（Unix 秒） */
        private long timeDateStamp;
        /** 模块名称/路径（如 C:\...\client.dll）；解析不到时为 "&lt;unknown&gt;" */
        private String name;
        /** 模块文件版本（由 VS_FIXEDFILEINFO 的 MS/LS 拼成，如 1.2.3.4），无版本资源时为 null */
        private String version;
    }

    /**
     * MINIDUMP_MEMORY_DESCRIPTOR 解析结果（内存区间）。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MemoryRange implements Serializable {
        private static final long serialVersionUID = 1L;
        /** 内存块起始虚拟地址 */
        private long start;
        /** 内存块大小，单位：字节 */
        private long size;
    }

    /**
     * MINIDUMP_DIRECTORY 条目（stream 目录项）。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RawStream implements Serializable {
        private static final long serialVersionUID = 1L;
        /** stream 类型 ID（MINIDUMP_STREAM_TYPE，如 7 = SystemInfoStream） */
        private int type;
        /** stream 类型可读名，由 type 转换；未知类型时为十六进制串 */
        private String name;
        /** stream 数据大小，单位：字节 */
        private long size;
        /** stream 数据在文件中的相对虚拟地址（RVA/偏移） */
        private long rva;
    }
}
