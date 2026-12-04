package net.kick.bis.domain.minidump.service;

/*
 * 文件职责：Windows Minidump（.mdmp / .dmp）只读解析，提取系统信息、异常、线程、模块、内存范围与原始 stream 目录。
 * 所属层：领域服务层（domain.minidump），由 MinidumpController 调用。
 * 关键依赖：java.nio 内存映射（FileChannel.map）+ MINIDUMP_HEADER/目录结构（小端）。
 * 数据流：文件路径 → 校验签名 MDMP → 读 stream 目录 → 按 3~9 号 stream 分别解析 → MinidumpResult（含 warnings）。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.minidump.model.valobj.MinidumpResult;
import net.kick.bis.types.common.FileTypeConstants;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 工具箱：Windows Minidump（.mdmp / .dmp）只读解析。
 *
 * <p>解析头部、stream 目录、系统信息、异常、线程、模块与内存范围，输出给前端查看。
 * 单个 stream 解析失败只记录 warning，不影响其余结果。
 *
 * <p>生命周期：Spring 单例（@Service），无可变字段。
 * 线程安全：STREAM_NAMES / EXCEPTION_NAMES 为类加载后只读的静态 Map；每次 parse 使用独立的
 * FileChannel 与 ByteBuffer，可并发调用。
 *
 * <p>持有的可变状态：无（常量表在静态初始化后只读）。
 */
@Slf4j
@Service
public class MinidumpService implements IMinidumpService {

    private static final long SIGNATURE = 0x504D444DL;
    private static final long MAX_FILE_BYTES = 2L * 1024 * 1024 * 1024 - 1;
    private static final int MAX_THREADS = 2048;
    private static final int MAX_MODULES = 4096;
    private static final int MAX_MEMORY_RANGES = 4096;
    private static final int MAX_STREAMS = 256;

    private static final Map<Integer, String> STREAM_NAMES = new HashMap<>();
    private static final Map<Long, String> EXCEPTION_NAMES = new HashMap<>();

    static {
        STREAM_NAMES.put(0, "UnusedStream");
        STREAM_NAMES.put(1, "ReservedStream0");
        STREAM_NAMES.put(2, "ReservedStream1");
        STREAM_NAMES.put(3, "ThreadListStream");
        STREAM_NAMES.put(4, "ModuleListStream");
        STREAM_NAMES.put(5, "MemoryListStream");
        STREAM_NAMES.put(6, "ExceptionStream");
        STREAM_NAMES.put(7, "SystemInfoStream");
        STREAM_NAMES.put(8, "ThreadExListStream");
        STREAM_NAMES.put(9, "Memory64ListStream");
        STREAM_NAMES.put(10, "CommentStreamA");
        STREAM_NAMES.put(11, "CommentStreamW");
        STREAM_NAMES.put(12, "HandleDataStream");
        STREAM_NAMES.put(13, "FunctionTableStream");
        STREAM_NAMES.put(14, "UnloadedModuleListStream");
        STREAM_NAMES.put(15, "MiscInfoStream");
        STREAM_NAMES.put(16, "MemoryInfoListStream");
        STREAM_NAMES.put(17, "ThreadInfoListStream");
        STREAM_NAMES.put(18, "HandleOperationListStream");
        STREAM_NAMES.put(19, "TokenStream");
        STREAM_NAMES.put(20, "JavaScriptDataStream");
        STREAM_NAMES.put(21, "SystemMemoryInfoStream");
        STREAM_NAMES.put(22, "ProcessVmCountersStream");
        STREAM_NAMES.put(23, "IptTraceStream");
        STREAM_NAMES.put(24, "ThreadNamesStream");

        EXCEPTION_NAMES.put(0xC0000005L, "ACCESS_VIOLATION");
        EXCEPTION_NAMES.put(0xC000001DL, "ILLEGAL_INSTRUCTION");
        EXCEPTION_NAMES.put(0xC0000094L, "INTEGER_DIVIDE_BY_ZERO");
        EXCEPTION_NAMES.put(0xC0000095L, "INTEGER_OVERFLOW");
        EXCEPTION_NAMES.put(0xC00000FDL, "STACK_OVERFLOW");
        EXCEPTION_NAMES.put(0xC0000409L, "STACK_BUFFER_OVERRUN");
        EXCEPTION_NAMES.put(0xC000041DL, "UNHANDLED_EXCEPTION");
        EXCEPTION_NAMES.put(0x80000003L, "BREAKPOINT");
        EXCEPTION_NAMES.put(0x80000004L, "SINGLE_STEP");
        EXCEPTION_NAMES.put(0xE06D7363L, "CPP_EXCEPTION");
        EXCEPTION_NAMES.put(0xE0434352L, "CLR_EXCEPTION");
    }

    /**
     * 只读映射转储文件，校验 MDMP 签名后按目录解析各 stream。
     *
     * @param rawPath 转储文件路径，仅接受 .mdmp / .dmp
     * @return 解析结果（valid=true；无法解析的 stream 表现在 warnings 中）
     * @throws IllegalArgumentException 路径为空、扩展名不符、文件不存在、过小/超过 2GB、签名不匹配
     * @throws IOException 打开或映射文件失败
     * 副作用：只读映射文件（READ_ONLY），不写入磁盘；堆外内存会在 GC 或显式清理前占用文件大小
     */
    @Override
    public MinidumpResult parse(String rawPath) throws IOException {
        String text = StringUtils.trimToEmpty(rawPath);
        if (text.isEmpty()) {
            throw new IllegalArgumentException("请先选择 .mdmp 或 .dmp 文件");
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(FileTypeConstants.mdmp()) && !lower.endsWith(FileTypeConstants.dmp())) {
            throw new IllegalArgumentException("请选择 .mdmp 或 .dmp 文件");
        }
        Path path = Paths.get(text);
        if (!Files.isRegularFile(path)) {
            throw new IllegalArgumentException("文件不存在：" + text);
        }
        long fileSize = Files.size(path);
        if (fileSize < 32) {
            throw new IllegalArgumentException("文件过小，不是有效的 minidump");
        }
        if (fileSize > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("转储文件超过 2GB，暂不支持");
        }

        List<String> warnings = new ArrayList<>();
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ)) {
            // MDMP 头部固定小端；后续所有 u16/u32/u64 读取都依赖这个 order
            ByteBuffer buffer = channel.map(FileChannel.MapMode.READ_ONLY, 0, fileSize);
            buffer.order(ByteOrder.LITTLE_ENDIAN);

            long signature = u32(buffer, 0);
            if (signature != SIGNATURE) {
                throw new IllegalArgumentException("不是有效的 minidump 文件（MDMP 签名不匹配）");
            }
            long version = u32(buffer, 4);
            long streamCount = u32(buffer, 8);
            long directoryRva = u32(buffer, 12);
            long timeDateStamp = u32(buffer, 24);

            List<MinidumpResult.RawStream> rawStreams = new ArrayList<>();
            Map<Integer, long[]> usefulStreams = new HashMap<>();
            parseDirectory(buffer, streamCount, directoryRva, rawStreams, usefulStreams, warnings);

            MinidumpResult.SystemInfo system = null;
            MinidumpResult.ExceptionInfo exception = null;
            List<MinidumpResult.ThreadInfo> threads = new ArrayList<>();
            List<MinidumpResult.ModuleInfo> modules = new ArrayList<>();
            List<MinidumpResult.MemoryRange> memoryRanges = new ArrayList<>();

            long[] systemStream = usefulStreams.get(7);
            if (systemStream != null) {
                system = guarded(warnings, "SystemInfoStream", () -> parseSystemInfo(buffer, systemStream));
            }

            long[] moduleStream = usefulStreams.get(4);
            if (moduleStream != null) {
                modules = guarded(warnings, "ModuleListStream",
                        () -> parseModules(buffer, moduleStream[0], moduleStream[1]));
            }
            modules.sort(Comparator.comparingLong(MinidumpResult.ModuleInfo::getBaseAddress));

            long[] threadStream = usefulStreams.get(3);
            if (threadStream != null) {
                threads = guarded(warnings, "ThreadListStream",
                        () -> parseThreads(buffer, threadStream[0], threadStream[1]));
            }

            long[] exceptionStream = usefulStreams.get(6);
            if (exceptionStream != null) {
                final List<MinidumpResult.ModuleInfo> moduleRef = modules;
                exception = guarded(warnings, "ExceptionStream",
                        () -> parseException(buffer, exceptionStream[0], exceptionStream[1], moduleRef));
            }

            long[] memoryStream = usefulStreams.get(5);
            if (memoryStream != null) {
                List<MinidumpResult.MemoryRange> ranges = guarded(warnings, "MemoryListStream",
                        () -> parseMemoryList(buffer, memoryStream[0], memoryStream[1]));
                if (ranges != null) {
                    memoryRanges.addAll(ranges);
                }
            }
            long[] memory64Stream = usefulStreams.get(9);
            if (memory64Stream != null) {
                List<MinidumpResult.MemoryRange> ranges = guarded(warnings, "Memory64ListStream",
                        () -> parseMemory64List(buffer, memory64Stream[0], memory64Stream[1]));
                if (ranges != null) {
                    memoryRanges.addAll(ranges);
                }
            }

            return MinidumpResult.builder()
                    .fileName(path.getFileName().toString())
                    .fileSize(fileSize)
                    .valid(true)
                    .signature("MDMP")
                    .version(version)
                    .streamCount((int) streamCount)
                    .timeDateStamp(timeDateStamp)
                    .system(system)
                    .exception(exception)
                    .threads(threads)
                    .modules(modules)
                    .memoryRanges(memoryRanges)
                    .rawStreams(rawStreams)
                    .warnings(warnings)
                    .build();
        }
    }

    // ==================== 目录与各 stream ====================

    /** 读取 stream 目录，记录全部原始条目并保留 3~9 号常用 stream 的偏移与长度。 */
    // TODO(重构): 目录 RVA/大小以 long 存储，但各解析方法都强转为 int 作为 ByteBuffer 下标；目前靠「文件 < 2GB」兜底，属于隐式契约，建议统一改用 long 下标工具方法或显式校验，避免后续放开体积限制时截断。
    private void parseDirectory(ByteBuffer buffer, long streamCount, long directoryRva,
                                List<MinidumpResult.RawStream> rawStreams,
                                Map<Integer, long[]> usefulStreams,
                                List<String> warnings) {
        if (streamCount < 0 || streamCount > MAX_STREAMS) {
            warnings.add("stream 数量异常: " + streamCount);
            return;
        }
        for (int i = 0; i < streamCount; i++) {
            long entryOff = directoryRva + i * 12L;
            if (!fits(buffer, entryOff, 12)) {
                warnings.add("stream 目录越界，已停止解析");
                return;
            }
            int type = i32(buffer, (int) entryOff);
            long size = u32(buffer, (int) entryOff + 4);
            long rva = u32(buffer, (int) entryOff + 8);
            rawStreams.add(MinidumpResult.RawStream.builder()
                    .type(type)
                    .name(streamName(type))
                    .size(size)
                    .rva(rva)
                    .build());
            if (type >= 3 && type <= 9 && !usefulStreams.containsKey(type)) {
                // 3=ThreadList 4=ModuleList 5=MemoryList 6=Exception 7=SystemInfo 8=ThreadEx 9=Memory64
                usefulStreams.put(type, new long[]{rva, size});
            }
        }
    }

    private MinidumpResult.SystemInfo parseSystemInfo(ByteBuffer buffer, long[] stream) {
        int offset = (int) stream[0];
        ensure(buffer, offset, 32);
        int architecture = u16(buffer, offset);
        int processors = buffer.get(offset + 6) & 0xFF;
        long major = u32(buffer, offset + 8);
        long minor = u32(buffer, offset + 12);
        long build = u32(buffer, offset + 16);
        long platform = u32(buffer, offset + 20);
        return MinidumpResult.SystemInfo.builder()
                .processorArchitecture(architecture)
                .architecture(architectureName(architecture))
                .numberOfProcessors(processors)
                .majorVersion((int) major)
                .minorVersion((int) minor)
                .buildNumber((int) build)
                .platformId((int) platform)
                .osVersion(major + "." + minor + "." + build)
                .build();
    }

    private List<MinidumpResult.ModuleInfo> parseModules(ByteBuffer buffer, long rva, long size) {
        int offset = (int) rva;
        ensure(buffer, offset, 4);
        long count = u32(buffer, offset);
        if (count > MAX_MODULES) {
            count = MAX_MODULES;
        }
        List<MinidumpResult.ModuleInfo> modules = new ArrayList<>((int) Math.min(count, 1024));
        for (int i = 0; i < count; i++) {
            int moduleOff = offset + 4 + i * 108;
            if (!fits(buffer, moduleOff, 108)) {
                break;
            }
            long base = u64(buffer, moduleOff);
            long imageSize = u32(buffer, moduleOff + 8);
            long timestamp = u32(buffer, moduleOff + 16);
            long nameRva = u32(buffer, moduleOff + 20);
            long versionMs = u32(buffer, moduleOff + 32);
            long versionLs = u32(buffer, moduleOff + 36);
            String name = readMinidumpString(buffer, nameRva);
            modules.add(MinidumpResult.ModuleInfo.builder()
                    .baseAddress(base)
                    .size(imageSize)
                    .timeDateStamp(timestamp)
                    .name(StringUtils.defaultIfBlank(name, "<unknown>"))
                    .version(formatVersion(versionMs, versionLs))
                    .build());
        }
        return modules;
    }

    private List<MinidumpResult.ThreadInfo> parseThreads(ByteBuffer buffer, long rva, long size) {
        int offset = (int) rva;
        ensure(buffer, offset, 4);
        long count = u32(buffer, offset);
        if (count > MAX_THREADS) {
            count = MAX_THREADS;
        }
        List<MinidumpResult.ThreadInfo> threads = new ArrayList<>((int) Math.min(count, 512));
        for (int i = 0; i < count; i++) {
            int threadOff = offset + 4 + i * 48;
            if (!fits(buffer, threadOff, 48)) {
                break;
            }
            threads.add(MinidumpResult.ThreadInfo.builder()
                    .threadId(u32(buffer, threadOff))
                    .suspendCount(u32(buffer, threadOff + 4))
                    .priorityClass(u32(buffer, threadOff + 8))
                    .priority(u32(buffer, threadOff + 12))
                    .teb(u64(buffer, threadOff + 16))
                    .stackStart(u64(buffer, threadOff + 24))
                    .stackSize(u32(buffer, threadOff + 32))
                    .build());
        }
        return threads;
    }

    /** 解析异常记录，并根据出错地址在模块列表中定位所属模块与偏移 */
    private MinidumpResult.ExceptionInfo parseException(ByteBuffer buffer, long rva, long size,
                                                        List<MinidumpResult.ModuleInfo> modules) {
        int offset = (int) rva;
        ensure(buffer, offset, 40);
        long threadId = u32(buffer, offset);
        long code = u32(buffer, offset + 8);
        long flags = u32(buffer, offset + 12);
        long address = u64(buffer, offset + 24);
        long numberParameters = u32(buffer, offset + 32);
        List<Long> parameters = new ArrayList<>();
        long parameterCount = Math.min(numberParameters, 15);
        for (int i = 0; i < parameterCount; i++) {
            int paramOff = offset + 40 + i * 8;
            if (!fits(buffer, paramOff, 8)) {
                break;
            }
            parameters.add(u64(buffer, paramOff));
        }

        String moduleName = null;
        long moduleOffset = 0;
        // 用「基址 <= 异常地址 < 基址+镜像大小」定位崩溃所属模块；模块已按基址排序，找到即停
        for (MinidumpResult.ModuleInfo module : modules) {
            long base = module.getBaseAddress();
            if (address >= base && address < base + module.getSize()) {
                moduleName = module.getName();
                moduleOffset = address - base;
                break;
            }
        }

        return MinidumpResult.ExceptionInfo.builder()
                .threadId(threadId)
                .code(code)
                .codeName(EXCEPTION_NAMES.getOrDefault(code, "UNKNOWN"))
                .flags(flags)
                .address(address)
                .moduleName(moduleName)
                .moduleOffset(moduleOffset)
                .parameters(parameters)
                .build();
    }

    private List<MinidumpResult.MemoryRange> parseMemoryList(ByteBuffer buffer, long rva, long size) {
        int offset = (int) rva;
        ensure(buffer, offset, 4);
        long count = u32(buffer, offset);
        if (count > MAX_MEMORY_RANGES) {
            count = MAX_MEMORY_RANGES;
        }
        List<MinidumpResult.MemoryRange> ranges = new ArrayList<>((int) Math.min(count, 256));
        for (int i = 0; i < count; i++) {
            int entryOff = offset + 4 + i * 16;
            if (!fits(buffer, entryOff, 16)) {
                break;
            }
            ranges.add(MinidumpResult.MemoryRange.builder()
                    .start(u64(buffer, entryOff))
                    .size(u32(buffer, entryOff + 8))
                    .build());
        }
        return ranges;
    }

    private List<MinidumpResult.MemoryRange> parseMemory64List(ByteBuffer buffer, long rva, long size) {
        int offset = (int) rva;
        ensure(buffer, offset, 16);
        long count = u64(buffer, offset);
        if (count < 0) {
            count = 0;
        } else if (count > MAX_MEMORY_RANGES) {
            count = MAX_MEMORY_RANGES;
        }
        List<MinidumpResult.MemoryRange> ranges = new ArrayList<>((int) Math.min(count, 256));
        for (int i = 0; i < count; i++) {
            int entryOff = offset + 16 + i * 16;
            if (!fits(buffer, entryOff, 16)) {
                break;
            }
            ranges.add(MinidumpResult.MemoryRange.builder()
                    .start(u64(buffer, entryOff))
                    .size(u64(buffer, entryOff + 8))
                    .build());
        }
        return ranges;
    }

    // ==================== 工具方法 ====================

    private interface StreamParser<T> {
        T parse();
    }

    private <T> T guarded(List<String> warnings, String label, StreamParser<T> parser) {
        try {
            return parser.parse();
        } catch (Exception e) {
            warnings.add(label + " 解析失败: " + e.getMessage());
            return null;
        }
    }

    private String readMinidumpString(ByteBuffer buffer, long rva) {
        if (rva <= 0 || rva > Integer.MAX_VALUE) {
            return null;
        }
        int offset = (int) rva;
        if (!fits(buffer, offset, 4)) {
            return null;
        }
        long byteLength = u32(buffer, offset);
        if (byteLength <= 0 || byteLength > 4096) {
            return null;
        }
        int charLength = (int) (byteLength / 2);
        if (!fits(buffer, offset + 4, charLength * 2)) {
            return null;
        }
        byte[] bytes = new byte[charLength * 2];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = buffer.get(offset + 4 + i);
        }
        return new String(bytes, StandardCharsets.UTF_16LE);
    }

    private String formatVersion(long ms, long ls) {
        if (ms == 0 && ls == 0) {
            return null;
        }
        return ((ms >> 16) & 0xFFFF) + "." + (ms & 0xFFFF) + "."
                + ((ls >> 16) & 0xFFFF) + "." + (ls & 0xFFFF);
    }

    private String architectureName(int architecture) {
        return switch (architecture) {
            case 0 -> "x86";
            case 5 -> "ARM";
            case 6 -> "IA64";
            case 9 -> "x64";
            case 12 -> "ARM64";
            default -> "Unknown(" + architecture + ")";
        };
    }

    private String streamName(int type) {
        return STREAM_NAMES.getOrDefault(type, "Stream(" + type + ")");
    }

    private boolean fits(ByteBuffer buffer, long offset, long length) {
        return offset >= 0 && length >= 0 && offset + length <= buffer.capacity();
    }

    private void ensure(ByteBuffer buffer, int offset, int length) {
        if (!fits(buffer, offset, length)) {
            throw new IllegalArgumentException("数据越界 offset=" + offset + " length=" + length);
        }
    }

    private int u16(ByteBuffer buffer, int offset) {
        ensure(buffer, offset, 2);
        return buffer.getShort(offset) & 0xFFFF;
    }

    private int i32(ByteBuffer buffer, int offset) {
        ensure(buffer, offset, 4);
        return buffer.getInt(offset);
    }

    private long u32(ByteBuffer buffer, int offset) {
        ensure(buffer, offset, 4);
        return buffer.getInt(offset) & 0xFFFFFFFFL;
    }

    private long u64(ByteBuffer buffer, int offset) {
        ensure(buffer, offset, 8);
        return buffer.getLong(offset);
    }
}
