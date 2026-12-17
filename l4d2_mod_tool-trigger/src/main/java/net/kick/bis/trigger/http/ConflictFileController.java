package net.kick.bis.trigger.http;

/*
 * 文件职责：冲突页文件多格式预览、二进制替换与导出 HTTP 接口。
 * 所属层：trigger / 接口层，只做参数校验、调用领域服务与返回统一 Response。
 * 关键依赖：AddonDirResolver、IConflictFileService、ConflictDtoConverter、VpkDtoConverter。
 * 边界：使用冲突组传入的 vpkPath 精确定位目标 Mod（VPK 路径归属校验由 ConflictFileService 负责）。
 */

import net.kick.bis.api.dto.ConflictExportRequestDTO;
import net.kick.bis.api.dto.ConflictFileInfoDTO;
import net.kick.bis.api.dto.VpkBspPreviewDTO;
import net.kick.bis.api.dto.VpkCommitResultResponseDTO;
import net.kick.bis.api.dto.VpkModelPreviewDTO;
import net.kick.bis.api.dto.VpkNavPreviewDTO;
import net.kick.bis.api.dto.VpkPcfPreviewDTO;
import net.kick.bis.api.dto.VpkPhyInfoDTO;
import net.kick.bis.api.dto.VpkVtfPreviewDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.conflict.service.IConflictFileService;
import net.kick.bis.domain.vpk.model.valobj.VpkFileData;
import net.kick.bis.domain.vpk.service.support.VpkContentTypes;
import net.kick.bis.trigger.http.converter.ConflictDtoConverter;
import net.kick.bis.trigger.http.converter.VpkDtoConverter;
import net.kick.bis.trigger.http.support.AddonDirResolver;
import net.kick.bis.types.enums.ResponseCode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;

/**
 * 冲突文件多格式预览与写回接口。
 *
 * <p>生命周期：Spring 单例（@RestController），无请求级状态。
 * 线程安全：依赖的领域服务负责读取与编辑会话并发控制。
 * 持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/conflicts")
public class ConflictFileController {

    private static final int DEFAULT_PREVIEW_BYTES = 32 * 1024 * 1024;

    @Autowired
    private IConflictFileService conflictFileService;

    @Autowired
    private ConflictDtoConverter conflictDtoConverter;

    @Autowired
    private VpkDtoConverter vpkDtoConverter;

    @Autowired
    private AddonDirResolver addonDirResolver;

    /** 读取指定 Mod 中冲突条目的基础信息（体积、是否外部卷）。 */
    @GetMapping("/file-info")
    public Response<ConflictFileInfoDTO> fileInfo(@RequestParam("vpkPath") String vpkPath,
                                                  @RequestParam("filePath") String filePath) throws IOException {
        if (isBlank(vpkPath) || isBlank(filePath)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "VPK 路径和文件路径不能为空");
        }
        Path addonDir = addonDirResolver.require();
        return Response.success(conflictDtoConverter.toFileInfoDTO(
                conflictFileService.info(addonDir, vpkPath, filePath)));
    }

    /** 读取条目原始字节，用于图片/音频预览。 */
    @GetMapping("/file")
    public ResponseEntity<byte[]> file(@RequestParam("vpkPath") String vpkPath,
                                       @RequestParam("filePath") String filePath,
                                       @RequestParam(value = "maxBytes", defaultValue = "" + DEFAULT_PREVIEW_BYTES)
                                       int maxBytes) throws IOException {
        if (isBlank(vpkPath) || isBlank(filePath)) {
            return ResponseEntity.badRequest().build();
        }
        Path addonDir = addonDirResolver.require();
        VpkFileData data = conflictFileService.file(addonDir, vpkPath, filePath, maxBytes);
        if (data == null || data.getData() == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(VpkContentTypes.detect(filePath)))
                .cacheControl(CacheControl.noStore())
                .body(data.getData());
    }

    /** 解析 .vtf 贴图并解码为 PNG 预览。 */
    @GetMapping("/vtf")
    public Response<VpkVtfPreviewDTO> vtf(@RequestParam("vpkPath") String vpkPath,
                                          @RequestParam("filePath") String filePath) throws IOException {
        if (isBlank(vpkPath) || isBlank(filePath)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "VPK 路径和文件路径不能为空");
        }
        Path addonDir = addonDirResolver.require();
        return Response.success(vpkDtoConverter.toVtfPreviewDTO(
                conflictFileService.vtf(addonDir, vpkPath, filePath)));
    }

    /** 解析 .pcf 粒子文件并返回只读结构预览。 */
    @GetMapping("/pcf")
    public Response<VpkPcfPreviewDTO> pcf(@RequestParam("vpkPath") String vpkPath,
                                          @RequestParam("filePath") String filePath) throws IOException {
        if (isBlank(vpkPath) || isBlank(filePath)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "VPK 路径和文件路径不能为空");
        }
        Path addonDir = addonDirResolver.require();
        return Response.success(vpkDtoConverter.toPcfPreviewDTO(
                conflictFileService.pcf(addonDir, vpkPath, filePath)));
    }

    /** 解析 .bsp 地图文件并返回只读结构预览。 */
    @GetMapping("/bsp")
    public Response<VpkBspPreviewDTO> bsp(@RequestParam("vpkPath") String vpkPath,
                                          @RequestParam("filePath") String filePath) throws IOException {
        if (isBlank(vpkPath) || isBlank(filePath)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "VPK 路径和文件路径不能为空");
        }
        Path addonDir = addonDirResolver.require();
        return Response.success(vpkDtoConverter.toBspPreviewDTO(
                conflictFileService.bsp(addonDir, vpkPath, filePath)));
    }

    /** 解析 .nav 导航网格文件并返回只读预览。 */
    @GetMapping("/nav")
    public Response<VpkNavPreviewDTO> nav(@RequestParam("vpkPath") String vpkPath,
                                          @RequestParam("filePath") String filePath) throws IOException {
        if (isBlank(vpkPath) || isBlank(filePath)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "VPK 路径和文件路径不能为空");
        }
        Path addonDir = addonDirResolver.require();
        return Response.success(vpkDtoConverter.toNavPreviewDTO(
                conflictFileService.nav(addonDir, vpkPath, filePath)));
    }

    /** 解析 Source 模型（.mdl/.vvd/.vtx）并返回 LOD0 预览元信息。 */
    @GetMapping("/model")
    public Response<VpkModelPreviewDTO> model(@RequestParam("vpkPath") String vpkPath,
                                              @RequestParam("filePath") String filePath) throws IOException {
        if (isBlank(vpkPath) || isBlank(filePath)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "VPK 路径和文件路径不能为空");
        }
        Path addonDir = addonDirResolver.require();
        return Response.success(vpkDtoConverter.toModelPreviewDTO(
                conflictFileService.model(addonDir, vpkPath, filePath)));
    }

    /** 读取模型 LOD0 网格二进制（L4MM：44 字节头 + 顶点 + uint32 索引）。 */
    @GetMapping("/model/mesh")
    public ResponseEntity<byte[]> modelMesh(@RequestParam("vpkPath") String vpkPath,
                                            @RequestParam("filePath") String filePath) throws IOException {
        if (isBlank(vpkPath) || isBlank(filePath)) {
            return ResponseEntity.badRequest().build();
        }
        Path addonDir = addonDirResolver.require();
        return binary(conflictFileService.modelMesh(addonDir, vpkPath, filePath));
    }

    /** 读取模型材质引用的基础贴图并解码为 PNG 预览。 */
    @GetMapping("/model/texture")
    public Response<VpkVtfPreviewDTO> modelTexture(@RequestParam("vpkPath") String vpkPath,
                                                   @RequestParam("filePath") String filePath) throws IOException {
        if (isBlank(vpkPath) || isBlank(filePath)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "VPK 路径和文件路径不能为空");
        }
        Path addonDir = addonDirResolver.require();
        return Response.success(vpkDtoConverter.toVtfPreviewDTO(
                conflictFileService.modelTexture(addonDir, vpkPath, filePath)));
    }

    /** 解析 .phy 物理碰撞文件并返回只读信息。 */
    @GetMapping("/phy")
    public Response<VpkPhyInfoDTO> phy(@RequestParam("vpkPath") String vpkPath,
                                       @RequestParam("filePath") String filePath) throws IOException {
        if (isBlank(vpkPath) || isBlank(filePath)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "VPK 路径和文件路径不能为空");
        }
        Path addonDir = addonDirResolver.require();
        return Response.success(vpkDtoConverter.toPhyInfoDTO(
                conflictFileService.phy(addonDir, vpkPath, filePath)));
    }

    /** 用本地文件替换指定 Mod 中的冲突条目并立即保存到该 VPK（自动备份原文件）。 */
    @PostMapping(value = "/file-replace", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Response<VpkCommitResultResponseDTO> replaceFile(@RequestParam("vpkPath") String vpkPath,
                                                            @RequestParam("filePath") String filePath,
                                                            @RequestPart("file") MultipartFile file)
            throws IOException {
        if (isBlank(vpkPath) || isBlank(filePath)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "VPK 路径和文件路径不能为空");
        }
        if (file == null) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "请选择要替换的文件");
        }
        Path addonDir = addonDirResolver.require();
        try (InputStream input = file.getInputStream()) {
            return Response.success(vpkDtoConverter.toCommitResultDTO(
                    conflictFileService.replace(addonDir, vpkPath, filePath, input, file.getSize())));
        }
    }

    /** 把 .nuc 解密后的源码导出为 .nut 文件（不改原 VPK）。 */
    @PostMapping("/export-nut")
    public Response<String> exportNut(@RequestBody ConflictExportRequestDTO request) throws IOException {
        if (request == null || isBlank(request.getVpkPath()) || isBlank(request.getFilePath())
                || isBlank(request.getTargetPath())) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(),
                    "VPK 路径、文件路径和导出路径不能为空");
        }
        Path addonDir = addonDirResolver.require();
        return Response.success(conflictFileService.exportNut(
                addonDir, request.getVpkPath(), request.getFilePath(), request.getTargetPath()));
    }

    /** 把模型 LOD0 网格导出为 OBJ 文件（不改原 VPK）。 */
    @PostMapping("/export-obj")
    public Response<String> exportObj(@RequestBody ConflictExportRequestDTO request) throws IOException {
        if (request == null || isBlank(request.getVpkPath()) || isBlank(request.getFilePath())
                || isBlank(request.getTargetPath())) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(),
                    "VPK 路径、文件路径和导出路径不能为空");
        }
        Path addonDir = addonDirResolver.require();
        return Response.success(conflictFileService.exportObj(
                addonDir, request.getVpkPath(), request.getFilePath(), request.getTargetPath()));
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** 二进制模型数据响应：不缓存，避免替换后读到旧网格 */
    private ResponseEntity<byte[]> binary(byte[] body) {
        if (body == null || body.length == 0) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .cacheControl(CacheControl.noStore())
                .body(body);
    }
}