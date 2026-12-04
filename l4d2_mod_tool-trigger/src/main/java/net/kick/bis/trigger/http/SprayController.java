package net.kick.bis.trigger.http;

/*
 * 文件职责：工具箱「喷漆制作」接口，提供图片预览、VTF/VMT 导出与打包安装到 addons。
 * 所属层：trigger / 接口层。
 * 关键依赖：domain.spray 的 SprayService（裁剪缩放、VTF 编码、调用 VpkService 打包）与 AddonDirResolver（addons 目录解析）。
 * 数据流：请求 DTO → SprayService 读取图片并生成 materials/vgui/logos/custom 结构 →
 *         导出到目标文件夹，或临时打包成 addons 下的 VPK。
 */

import net.kick.bis.api.dto.SprayExportResultDTO;
import net.kick.bis.api.dto.SprayInstallResultDTO;
import net.kick.bis.api.dto.SprayMakeRequestDTO;
import net.kick.bis.api.dto.SprayPreviewDTO;
import net.kick.bis.api.dto.SprayPreviewRequestDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.spray.service.ISprayService;
import net.kick.bis.trigger.http.converter.SprayDtoConverter;
import net.kick.bis.trigger.http.support.AddonDirResolver;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

/**
 * 工具箱：喷漆制作。
 *
 * <p>生命周期：Spring 单例 Bean，构造器注入。
 * 线程安全：本类无状态；编解码与临时目录均为方法内局部对象，可并发调用。
 *
 * <p>持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/tools/spray")
public class SprayController {

    @Autowired
    private ISprayService sprayService;

    @Autowired
    private AddonDirResolver addonDirResolver;

    @Autowired
    private SprayDtoConverter sprayDtoConverter;

    /**
     * 生成喷漆预览：读取图片并转成 base64 data URL。
     *
     * @param requestDTO 请求体，path 为本地图片路径
     * @return 图片名、data URL、原始宽高；参数非法返回 0002，读取失败返回 0007
     * 异常：IllegalArgumentException 转 0002，IOException 转 0007，其余由全局处理器转换
     * 副作用：只读图片文件（整张读入内存，超过 25MB 直接拒绝）
     */
    @PostMapping("/preview")
    public Response<SprayPreviewDTO> preview(@RequestBody SprayPreviewRequestDTO requestDTO) throws IOException {
        return Response.success(sprayDtoConverter.toPreviewDTO(
                sprayService.preview(requestDTO == null ? null : requestDTO.getPath())));
    }

    /**
     * 导出喷漆：生成 VTF/VMT 到指定目录，重名自动追加序号。
     *
     * @param requestDTO 含 sourcePath（必填）、size（默认 256，仅支持 64/128/256/512/1024）、name、targetDir
     * @return 输出目录、最终文件名与两个文件的路径；参数非法返回 0002，写入失败返回 0007
     * 异常：IllegalArgumentException 转 0002，IOException 转 0007
     * 副作用：在 targetDir 写入 .vtf 与 .vmt 文件
     */
    @PostMapping("/export")
    public Response<SprayExportResultDTO> export(@RequestBody SprayMakeRequestDTO requestDTO) throws IOException {
        return Response.success(sprayDtoConverter.toExportResultDTO(
                sprayService.export(
                        requestDTO == null ? null : requestDTO.getSourcePath(),
                        requestDTO == null ? 256 : requestDTO.getSize(),
                        requestDTO == null ? null : requestDTO.getName(),
                        requestDTO == null ? null : requestDTO.getTargetDir())));
    }

    /**
     * 安装喷漆：在临时目录生成 logos 结构后打包成 addons 下的 VPK。
     *
     * @param requestDTO 含 sourcePath、size（默认 256）、name、packageName（空则沿用纹理名）
     * @return 包名、输出 VPK 路径与文件计数；未配置 addons 返回 0006，参数非法返回 0002，IO 失败返回 0007
     * 异常：IllegalArgumentException 转 0002，IOException 转 0007
     * 副作用：写临时目录并在 addons 目录生成 .vpk（同名自动追加序号），结束时删除临时目录
     */
    @PostMapping("/install")
    public Response<SprayInstallResultDTO> install(@RequestBody SprayMakeRequestDTO requestDTO) throws IOException {
        String addonDir = addonDirResolver.require().toString();

        return Response.success(sprayDtoConverter.toInstallResultDTO(
                sprayService.install(
                        requestDTO == null ? null : requestDTO.getSourcePath(),
                        requestDTO == null ? 256 : requestDTO.getSize(),
                        requestDTO == null ? null : requestDTO.getName(),
                        requestDTO == null ? null : requestDTO.getPackageName(),
                        addonDir)));
    }
}
