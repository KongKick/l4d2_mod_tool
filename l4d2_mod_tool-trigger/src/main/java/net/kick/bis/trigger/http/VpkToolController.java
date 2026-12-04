package net.kick.bis.trigger.http;

/*
 * 文件职责：工具箱「VPK 解包 / 打包」接口，是单文件 VPK 的通用格式转换入口。
 * 所属层：trigger / 接口层。
 * 关键依赖：domain.vpk 的 VpkService（解包走 VpkArchive，打包自行生成 v1 目录树）。
 * 数据流：请求 DTO → 参数校验 → 服务层读写磁盘 → VpkUnpackResultDTO / VpkPackResultDTO。
 */

import net.kick.bis.api.dto.VpkPackRequestDTO;
import net.kick.bis.api.dto.VpkPackResultDTO;
import net.kick.bis.api.dto.VpkUnpackRequestDTO;
import net.kick.bis.api.dto.VpkUnpackResultDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.vpk.model.valobj.VpkPackResult;
import net.kick.bis.domain.vpk.model.valobj.VpkUnpackResult;
import net.kick.bis.domain.vpk.service.IVpkService;
import net.kick.bis.trigger.http.converter.VpkDtoConverter;
import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

/**
 * 工具箱：VPK 解包 / 打包。
 *
 * <p>生命周期：Spring 单例 Bean，构造器注入 VpkToolService。
 * 线程安全：无状态；每次请求使用独立的输出目录/文件，但同一目标目录并发写仍可能重名竞争（服务层按存在性取名）。
 *
 * <p>持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/tools/vpk")
public class VpkToolController {

    @Autowired
    private IVpkService vpkService;

    @Autowired
    private VpkDtoConverter vpkDtoConverter;

    /**
     * 解包单个 VPK 到目标目录下的同名新建文件夹（外部归档条目跳过）。
     *
     * @param requestDTO 含 vpkPath（必须是 .vpk）与 targetRoot（已存在的目录）
     * @return 目标目录与文件计数；参数非法返回 0002，IO 失败返回 0007，其他异常返回 UN_ERROR
     * 异常：IllegalArgumentException 转 0002，IOException 转 0007，其余由全局处理器转换
     * 副作用：在目标目录创建新文件夹并写入解包文件；拦截绝对路径与 .. 路径穿越
     */
    @PostMapping("/unpack")
    public Response<VpkUnpackResultDTO> unpack(@RequestBody VpkUnpackRequestDTO requestDTO) throws IOException {
        VpkUnpackResult vpkUnpackResult = vpkService.unpack(
                requestDTO == null ? null : requestDTO.getVpkPath(),
                requestDTO == null ? null : requestDTO.getTargetRoot());

        return Response.success(vpkDtoConverter.toUnpackResultDTO(vpkUnpackResult));
    }

    /**
     * 把目录递归打包成 v1 单文件 VPK（按 ext → dir → name 排序）。
     *
     * @param requestDTO 含 sourceDir（已存在目录）、outputDir（已存在目录）、outputName（可空）
     * @return 输出路径与文件计数；参数非法返回 0002，IO 失败返回 0007，其他异常返回 UN_ERROR
     * 异常：IllegalArgumentException 转 0002，IOException 转 0007，其余由全局处理器转换
     * 副作用：在 outputDir 生成 .vpk（同名追加序号）；写入失败会删除半成品文件
     */
    @PostMapping("/pack")
    public Response<VpkPackResultDTO> pack(@RequestBody VpkPackRequestDTO requestDTO) throws IOException {
        VpkPackResult vpkPackResult = vpkService.pack(
                requestDTO == null ? null : requestDTO.getSourceDir(),
                requestDTO == null ? null : requestDTO.getOutputDir(),
                requestDTO == null ? null : requestDTO.getOutputName());
        return Response.success(vpkDtoConverter.toPackResultDTO(vpkPackResult));
    }
}
