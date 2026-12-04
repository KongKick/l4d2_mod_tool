package net.kick.bis.trigger.http.converter;

import net.kick.bis.api.dto.MinidumpResultDTO;
import net.kick.bis.domain.minidump.model.valobj.MinidumpResult;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Minidump 领域模型 → API DTO 的映射。
 *
 * <p>顶层标量字段用 BeanUtils 拷贝，嵌套结构与列表逐项映射，
 * 避免 Controller 里堆积大段复制代码。无状态，可由多个请求并发复用。
 */
@Component
public class MinidumpDtoConverter {

    /**
     * 解析结果转响应 DTO。
     *
     * @param result 领域层解析结果，不能为 null
     * @return 与原实现字段一致的响应对象；system/exception 为 null 时保持 null
     */
    public MinidumpResultDTO toDTO(MinidumpResult result) {
        MinidumpResultDTO resultDTO = new MinidumpResultDTO();
        BeanUtils.copyProperties(result, resultDTO,
                "system", "exception", "threads", "modules", "memoryRanges", "rawStreams");

        if (result.getSystem() != null) {
            MinidumpResultDTO.SystemInfo systemInfoDTO = new MinidumpResultDTO.SystemInfo();
            BeanUtils.copyProperties(result.getSystem(), systemInfoDTO);
            resultDTO.setSystem(systemInfoDTO);
        }
        if (result.getException() != null) {
            MinidumpResultDTO.ExceptionInfo exceptionInfoDTO = new MinidumpResultDTO.ExceptionInfo();
            BeanUtils.copyProperties(result.getException(), exceptionInfoDTO);
            resultDTO.setException(exceptionInfoDTO);
        }

        resultDTO.setThreads(toThreadDTOList(result.getThreads()));
        resultDTO.setModules(toModuleDTOList(result.getModules()));
        resultDTO.setMemoryRanges(toMemoryRangeDTOList(result.getMemoryRanges()));
        resultDTO.setRawStreams(toRawStreamDTOList(result.getRawStreams()));
        return resultDTO;
    }

    /** 线程列表映射；null 入参返回 null，保持原 Controller 的空值语义 */
    private List<MinidumpResultDTO.ThreadInfo> toThreadDTOList(List<MinidumpResult.ThreadInfo> threads) {
        if (threads == null) {
            return null;
        }
        List<MinidumpResultDTO.ThreadInfo> result = new ArrayList<>(threads.size());
        for (MinidumpResult.ThreadInfo thread : threads) {
            MinidumpResultDTO.ThreadInfo dto = new MinidumpResultDTO.ThreadInfo();
            BeanUtils.copyProperties(thread, dto);
            result.add(dto);
        }
        return result;
    }

    private List<MinidumpResultDTO.ModuleInfo> toModuleDTOList(List<MinidumpResult.ModuleInfo> modules) {
        if (modules == null) {
            return null;
        }
        List<MinidumpResultDTO.ModuleInfo> result = new ArrayList<>(modules.size());
        for (MinidumpResult.ModuleInfo module : modules) {
            MinidumpResultDTO.ModuleInfo dto = new MinidumpResultDTO.ModuleInfo();
            BeanUtils.copyProperties(module, dto);
            result.add(dto);
        }
        return result;
    }

    private List<MinidumpResultDTO.MemoryRange> toMemoryRangeDTOList(List<MinidumpResult.MemoryRange> memoryRanges) {
        List<MinidumpResultDTO.MemoryRange> result = new ArrayList<>();
        if (memoryRanges == null) {
            return result;
        }
        for (MinidumpResult.MemoryRange memoryRange : memoryRanges) {
            MinidumpResultDTO.MemoryRange dto = new MinidumpResultDTO.MemoryRange();
            BeanUtils.copyProperties(memoryRange, dto);
            result.add(dto);
        }
        return result;
    }

    private List<MinidumpResultDTO.RawStream> toRawStreamDTOList(List<MinidumpResult.RawStream> rawStreams) {
        List<MinidumpResultDTO.RawStream> result = new ArrayList<>();
        if (rawStreams == null) {
            return result;
        }
        for (MinidumpResult.RawStream rawStream : rawStreams) {
            MinidumpResultDTO.RawStream dto = new MinidumpResultDTO.RawStream();
            BeanUtils.copyProperties(rawStream, dto);
            result.add(dto);
        }
        return result;
    }
}
