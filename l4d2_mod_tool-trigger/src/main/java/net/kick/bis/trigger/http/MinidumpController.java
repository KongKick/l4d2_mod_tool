package net.kick.bis.trigger.http;

/*
 * 文件职责：崩溃转储（.mdmp/.dmp）解析接口，是「工具箱」下的只读诊断能力。
 * 所属层：trigger / 接口层。
 * 关键依赖：domain 的 IMinidumpService（MDMP 二进制解析）。
 * 数据流：POST 路径 → IMinidumpService.parse 读取本地文件并按 stream 解析 → 映射为 MinidumpResultDTO 返回。
 */

import net.kick.bis.api.dto.MinidumpParseRequestDTO;
import net.kick.bis.api.dto.MinidumpResultDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.minidump.service.IMinidumpService;
import net.kick.bis.trigger.http.converter.MinidumpDtoConverter;
import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

/**
 * 工具箱：崩溃转储查看。
 *
 * <p>生命周期：Spring 单例 Bean，构造器注入 IMinidumpService。
 * 线程安全：无状态；每次解析使用独立的 FileChannel 与堆外映射。
 *
 * <p>持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/tools/minidump")
public class MinidumpController {

    @Autowired
    private IMinidumpService minidumpService;

    @Autowired
    private MinidumpDtoConverter dtoConverter;

    /**
     * 解析指定路径的 minidump 文件。
     *
     * @param requestDTO 请求体，path 为 .mdmp/.dmp 的本地绝对路径
     * @return 解析结果；参数非法返回 0002，IO 失败返回 0007，其他异常返回 UN_ERROR
     * 异常：由全局异常处理器统一转换
     * 副作用：只读文件（以只读模式映射），不写入磁盘
     */
    @PostMapping("/parse")
    public Response<MinidumpResultDTO> parse(@RequestBody MinidumpParseRequestDTO requestDTO) throws IOException {
        return Response.success(dtoConverter.toDTO(
                minidumpService.parse(requestDTO == null ? null : requestDTO.getPath())));
    }
}
