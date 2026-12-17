package net.kick.bis.trigger.http;

/*
 * 文件职责：Mod VPK「浏览内容」与编辑会话 HTTP 接口。
 * 所属层：trigger / 接口层，只做参数校验、调用领域服务与返回统一 Response。
 * 关键依赖：AddonDirResolver、IModVpkContentService、VpkDtoConverter。
 * 数据流：fileName → AddonDirResolver 配置目录 → mod 领域定位 VPK → vpk 领域读取/编辑 → DTO。
 * 边界：Controller 不接受磁盘绝对路径；编辑接口只接受 fileName + VPK 内部 path。
 */

import net.kick.bis.api.dto.VpkBspPreviewDTO;
import net.kick.bis.api.dto.VpkCommitResultResponseDTO;
import net.kick.bis.api.dto.VpkContentResponseDTO;
import net.kick.bis.api.dto.VpkEditFileResponseDTO;
import net.kick.bis.api.dto.VpkEditSessionRequestDTO;
import net.kick.bis.api.dto.VpkEditSessionResponseDTO;
import net.kick.bis.api.dto.VpkModelPreviewDTO;
import net.kick.bis.api.dto.VpkNutExportRequestDTO;
import net.kick.bis.api.dto.VpkNavPreviewDTO;
import net.kick.bis.api.dto.VpkObjExportRequestDTO;
import net.kick.bis.api.dto.VpkPcfPreviewDTO;
import net.kick.bis.api.dto.VpkPhyInfoDTO;
import net.kick.bis.api.dto.VpkTextFileDTO;
import net.kick.bis.api.dto.VpkTextSaveRequestDTO;
import net.kick.bis.api.dto.VpkVtfPreviewDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.mod.service.IModVpkContentService;
import net.kick.bis.domain.vpk.model.valobj.VpkFileData;
import net.kick.bis.domain.vpk.service.support.VpkContentTypes;
import net.kick.bis.trigger.http.converter.VpkDtoConverter;
import net.kick.bis.trigger.http.support.AddonDirResolver;
import net.kick.bis.types.enums.ResponseCode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;

/**
 * Mod VPK 内容接口。
 *
 * <p>生命周期：Spring 单例（@RestController），无请求级状态。
 * 线程安全：依赖的领域服务负责编辑会话的并发控制。
 * 持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/mods/vpk")
public class ModVpkContentController {

    private static final int DEFAULT_PREVIEW_BYTES = 32 * 1024 * 1024;
    private static final int DEFAULT_TEXT_BYTES = 256 * 1024;

    @Autowired
    private IModVpkContentService modVpkContentService;

    @Autowired
    private VpkDtoConverter vpkDtoConverter;

    @Autowired
    private AddonDirResolver addonDirResolver;

    /**
     * 读取 VPK 目录树摘要。
     *
     * @param fileName Mod 文件名
     * @return 版本、统计、可编辑性与扁平条目列表
     * 副作用：只读 VPK，不创建临时目录
     */
    @GetMapping("/entries")
    public Response<VpkContentResponseDTO> entries(@RequestParam("fileName") String fileName)
            throws IOException {
        if (isBlank(fileName)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "文件名不能为空");
        }
        String addonDir = addonDirResolver.require().toString();
        return Response.success(vpkDtoConverter.toContentResponseDTO(
                modVpkContentService.content(addonDir, fileName)));
    }

    /**
     * 读取条目开头一段原始字节，用于图片/二进制预览。
     *
     * @param fileName Mod 文件名
     * @param path     VPK 内部路径
     * @param maxBytes 最多返回字节数
     * @return 原始字节与按扩展名推断的 Content-Type
     * 副作用：只读 VPK，不写临时文件
     */
    @GetMapping("/file")
    public ResponseEntity<byte[]> file(@RequestParam("fileName") String fileName,
                                       @RequestParam("path") String path,
                                       @RequestParam(value = "maxBytes", defaultValue = "" + DEFAULT_PREVIEW_BYTES)
                                       int maxBytes) throws IOException {
        if (isBlank(fileName) || isBlank(path)) {
            return ResponseEntity.badRequest().build();
        }
        String addonDir = addonDirResolver.require().toString();
        VpkFileData data = modVpkContentService.file(addonDir, fileName, path, maxBytes);
        if (data == null || data.getData() == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(VpkContentTypes.detect(path)))
                .cacheControl(CacheControl.noStore())
                .body(data.getData());
    }

    /**
     * 读取文本条目并解码，供只读预览。
     *
     * @param fileName Mod 文件名
     * @param path     VPK 内部路径
     * @param maxBytes 最多读取字节数
     * @return 文本、编码、换行方式
     * 副作用：只读 VPK
     */
    @GetMapping("/text")
    public Response<VpkTextFileDTO> text(@RequestParam("fileName") String fileName,
                                         @RequestParam("path") String path,
                                         @RequestParam(value = "maxBytes", defaultValue = "" + DEFAULT_TEXT_BYTES)
                                         int maxBytes) throws IOException {
        if (isBlank(fileName) || isBlank(path)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "文件名和内部路径不能为空");
        }
        String addonDir = addonDirResolver.require().toString();
        return Response.success(vpkDtoConverter.toTextFileDTO(
                modVpkContentService.text(addonDir, fileName, path, maxBytes)));
    }

    /**
     * 解析 .vtf 贴图并解码为 PNG 预览。
     *
     * @param fileName Mod 文件名
     * @param path     VPK 内部路径
     * @return 贴图元信息与 base64 PNG；格式不支持时 decodable=false 并给出原因
     */
    @GetMapping("/vtf")
    public Response<VpkVtfPreviewDTO> vtf(@RequestParam("fileName") String fileName,
                                          @RequestParam("path") String path) throws IOException {
        if (isBlank(fileName) || isBlank(path)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "文件名和内部路径不能为空");
        }
        String addonDir = addonDirResolver.require().toString();
        return Response.success(vpkDtoConverter.toVtfPreviewDTO(
                modVpkContentService.vtf(addonDir, fileName, path)));
    }

    /**
     * 读取编辑会话中的 .vtf（工作区有替换时优先替换后的版本）并解码预览。
     */
    @GetMapping("/edit-session/{sessionId}/vtf")
    public Response<VpkVtfPreviewDTO> readEditVtf(@PathVariable("sessionId") String sessionId,
                                                  @RequestParam("path") String path) throws IOException {
        if (isBlank(sessionId) || isBlank(path)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "会话 ID 和内部路径不能为空");
        }
        return Response.success(vpkDtoConverter.toVtfPreviewDTO(
                modVpkContentService.readEditVtf(sessionId, path)));
    }

    /**
     * 解析 .pcf 粒子文件并返回只读结构预览。
     *
     * @param fileName Mod 文件名
     * @param path     VPK 内部路径
     * @return DMX 版本、粒子系统及其组件/属性；无法解析时 decodable=false 并给出原因
     */
    @GetMapping("/pcf")
    public Response<VpkPcfPreviewDTO> pcf(@RequestParam("fileName") String fileName,
                                          @RequestParam("path") String path) throws IOException {
        if (isBlank(fileName) || isBlank(path)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "文件名和内部路径不能为空");
        }
        String addonDir = addonDirResolver.require().toString();
        return Response.success(vpkDtoConverter.toPcfPreviewDTO(
                modVpkContentService.pcf(addonDir, fileName, path)));
    }

    /**
     * 读取编辑会话中的 .pcf（工作区有替换时优先替换后的版本）并返回只读结构预览。
     */
    @GetMapping("/edit-session/{sessionId}/pcf")
    public Response<VpkPcfPreviewDTO> readEditPcf(@PathVariable("sessionId") String sessionId,
                                                  @RequestParam("path") String path) throws IOException {
        if (isBlank(sessionId) || isBlank(path)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "会话 ID 和内部路径不能为空");
        }
        return Response.success(vpkDtoConverter.toPcfPreviewDTO(
                modVpkContentService.readEditPcf(sessionId, path)));
    }

    /**
     * 解析 .bsp 地图文件并返回只读结构预览。
     *
     * @param fileName Mod 文件名
     * @param path     VPK 内部路径
     * @return 地图统计、实体、材质与 lump 概览；无法解析时 decodable=false 并给出原因
     */
    @GetMapping("/bsp")
    public Response<VpkBspPreviewDTO> bsp(@RequestParam("fileName") String fileName,
                                          @RequestParam("path") String path) throws IOException {
        if (isBlank(fileName) || isBlank(path)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "文件名和内部路径不能为空");
        }
        String addonDir = addonDirResolver.require().toString();
        return Response.success(vpkDtoConverter.toBspPreviewDTO(
                modVpkContentService.bsp(addonDir, fileName, path)));
    }

    /**
     * 读取编辑会话中的 .bsp（工作区有替换时优先替换后的版本）并返回只读结构预览。
     */
    @GetMapping("/edit-session/{sessionId}/bsp")
    public Response<VpkBspPreviewDTO> readEditBsp(@PathVariable("sessionId") String sessionId,
                                                  @RequestParam("path") String path) throws IOException {
        if (isBlank(sessionId) || isBlank(path)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "会话 ID 和内部路径不能为空");
        }
        return Response.success(vpkDtoConverter.toBspPreviewDTO(
                modVpkContentService.readEditBsp(sessionId, path)));
    }

    /**
     * 解析 .nav 导航网格文件并返回只读预览（区域、连接、梯子、包围盒）。
     *
     * @param fileName Mod 文件名
     * @param path     VPK 内部路径
     * @return 导航统计与区域摘要；无法解析时 decodable=false 并给出原因
     */
    @GetMapping("/nav")
    public Response<VpkNavPreviewDTO> nav(@RequestParam("fileName") String fileName,
                                          @RequestParam("path") String path) throws IOException {
        if (isBlank(fileName) || isBlank(path)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "文件名和内部路径不能为空");
        }
        String addonDir = addonDirResolver.require().toString();
        return Response.success(vpkDtoConverter.toNavPreviewDTO(
                modVpkContentService.nav(addonDir, fileName, path)));
    }

    /**
     * 读取编辑会话中的 .nav（工作区有替换时优先替换后的版本）并返回只读预览。
     */
    @GetMapping("/edit-session/{sessionId}/nav")
    public Response<VpkNavPreviewDTO> readEditNav(@PathVariable("sessionId") String sessionId,
                                                  @RequestParam("path") String path) throws IOException {
        if (isBlank(sessionId) || isBlank(path)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "会话 ID 和内部路径不能为空");
        }
        return Response.success(vpkDtoConverter.toNavPreviewDTO(
                modVpkContentService.readEditNav(sessionId, path)));
    }

    /**
     * 解析 Source 模型（.mdl / .vvd / .vtx）并返回只读预览元信息。
     *
     * @param fileName Mod 文件名
     * @param path     VPK 内部路径（.mdl / .vvd / .vtx 任一个均可，内部统一按同名 .mdl 定位）
     * @return 模型统计、骨骼、部件、材质与包围盒；无法解析时 decodable=false 并给出原因
     */
    @GetMapping("/model")
    public Response<VpkModelPreviewDTO> model(@RequestParam("fileName") String fileName,
                                              @RequestParam("path") String path) throws IOException {
        if (isBlank(fileName) || isBlank(path)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "文件名和内部路径不能为空");
        }
        String addonDir = addonDirResolver.require().toString();
        return Response.success(vpkDtoConverter.toModelPreviewDTO(
                modVpkContentService.model(addonDir, fileName, path)));
    }

    /**
     * 读取编辑会话中的模型并返回只读预览元信息（工作区有替换时优先替换后的版本）。
     */
    @GetMapping("/edit-session/{sessionId}/model")
    public Response<VpkModelPreviewDTO> readEditModel(@PathVariable("sessionId") String sessionId,
                                                      @RequestParam("path") String path) throws IOException {
        if (isBlank(sessionId) || isBlank(path)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "会话 ID 和内部路径不能为空");
        }
        return Response.success(vpkDtoConverter.toModelPreviewDTO(
                modVpkContentService.readEditModel(sessionId, path)));
    }

    /**
     * 读取模型的 LOD0 网格二进制数据（顶点与索引）。
     *
     * <p>布局见 VpkModelMeshCodec：44 字节头 + 每顶点 32 字节（位置、法线、UV）+ uint32 索引。
     * 各网格的顶点与索引范围由 /model 返回的 parts[].meshes[] 给出。
     *
     * @return application/octet-stream 二进制；模型不可解析时返回 400
     */
    @GetMapping("/model/mesh")
    public ResponseEntity<byte[]> modelMesh(@RequestParam("fileName") String fileName,
                                            @RequestParam("path") String path) throws IOException {
        if (isBlank(fileName) || isBlank(path)) {
            return ResponseEntity.badRequest().build();
        }
        String addonDir = addonDirResolver.require().toString();
        return binary(modVpkContentService.modelMesh(addonDir, fileName, path));
    }

    /**
     * 读取编辑会话中模型的 LOD0 网格二进制数据（工作区有替换时优先替换后的版本）。
     */
    @GetMapping("/edit-session/{sessionId}/model/mesh")
    public ResponseEntity<byte[]> readEditModelMesh(@PathVariable("sessionId") String sessionId,
                                                    @RequestParam("path") String path) throws IOException {
        if (isBlank(sessionId) || isBlank(path)) {
            return ResponseEntity.badRequest().build();
        }
        return binary(modVpkContentService.readEditModelMesh(sessionId, path));
    }

    /**
     * 读取模型材质使用的基础贴图并解码为 PNG 预览。
     *
     * @param path 贴图的 VPK 内部路径（取 /model 返回的 materials[].texturePath）
     * @return 贴图元信息与 base64 PNG
     */
    @GetMapping("/model/texture")
    public Response<VpkVtfPreviewDTO> modelTexture(@RequestParam("fileName") String fileName,
                                                   @RequestParam("path") String path) throws IOException {
        if (isBlank(fileName) || isBlank(path)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "文件名和内部路径不能为空");
        }
        String addonDir = addonDirResolver.require().toString();
        return Response.success(vpkDtoConverter.toVtfPreviewDTO(
                modVpkContentService.modelTexture(addonDir, fileName, path)));
    }

    /**
     * 读取编辑会话中模型材质使用的基础贴图并解码为 PNG 预览（优先返回工作区版本）。
     */
    @GetMapping("/edit-session/{sessionId}/model/texture")
    public Response<VpkVtfPreviewDTO> readEditModelTexture(@PathVariable("sessionId") String sessionId,
                                                           @RequestParam("path") String path) throws IOException {
        if (isBlank(sessionId) || isBlank(path)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "会话 ID 和内部路径不能为空");
        }
        return Response.success(vpkDtoConverter.toVtfPreviewDTO(
                modVpkContentService.readEditModelTexture(sessionId, path)));
    }

    /**
     * 解析 .phy 物理碰撞文件并返回只读信息（文件头、碰撞体参数与编辑参数）。
     *
     * @return 无法解析时 decodable=false 并给出原因
     */
    @GetMapping("/phy")
    public Response<VpkPhyInfoDTO> phy(@RequestParam("fileName") String fileName,
                                       @RequestParam("path") String path) throws IOException {
        if (isBlank(fileName) || isBlank(path)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "文件名和内部路径不能为空");
        }
        String addonDir = addonDirResolver.require().toString();
        return Response.success(vpkDtoConverter.toPhyInfoDTO(
                modVpkContentService.phy(addonDir, fileName, path)));
    }

    /**
     * 读取编辑会话中的 .phy 物理碰撞文件并返回只读信息（工作区有替换时优先替换后的版本）。
     */
    @GetMapping("/edit-session/{sessionId}/phy")
    public Response<VpkPhyInfoDTO> readEditPhy(@PathVariable("sessionId") String sessionId,
                                               @RequestParam("path") String path) throws IOException {
        if (isBlank(sessionId) || isBlank(path)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "会话 ID 和内部路径不能为空");
        }
        return Response.success(vpkDtoConverter.toPhyInfoDTO(
                modVpkContentService.readEditPhy(sessionId, path)));
    }

    /**
     * 创建写时复制编辑会话；不可编辑时返回 editable=false 与原因。
     */
    @PostMapping("/edit-session")
    public Response<VpkEditSessionResponseDTO> beginEdit(@RequestBody VpkEditSessionRequestDTO request)
            throws IOException {
        if (request == null || isBlank(request.getFileName())) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "文件名不能为空");
        }
        String addonDir = addonDirResolver.require().toString();
        return Response.success(vpkDtoConverter.toEditSessionDTO(
                modVpkContentService.beginEdit(addonDir, request.getFileName())));
    }

    /**
     * 读取编辑会话中的文本；若工作区已有修改，返回工作区版本。
     */
    @GetMapping("/edit-session/{sessionId}/text")
    public Response<VpkTextFileDTO> readEditText(@PathVariable("sessionId") String sessionId,
                                                 @RequestParam("path") String path) throws IOException {
        if (isBlank(sessionId) || isBlank(path)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "会话 ID 和内部路径不能为空");
        }
        return Response.success(vpkDtoConverter.toTextFileDTO(
                modVpkContentService.readEditText(sessionId, path)));
    }

    /**
     * 读取编辑会话中的原始字节；工作区已有替换时优先返回替换后的内容。
     *
     * <p>用于图片/二进制文件导入替换后的即时预览，不修改原 VPK。
     */
    @GetMapping("/edit-session/{sessionId}/file")
    public ResponseEntity<byte[]> readEditFile(@PathVariable("sessionId") String sessionId,
                                               @RequestParam("path") String path,
                                               @RequestParam(value = "maxBytes", defaultValue = "" + DEFAULT_PREVIEW_BYTES)
                                               int maxBytes) throws IOException {
        if (isBlank(sessionId) || isBlank(path)) {
            return ResponseEntity.badRequest().build();
        }
        VpkFileData data = modVpkContentService.readEditFile(sessionId, path, maxBytes);
        if (data == null || data.getData() == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(VpkContentTypes.detect(path)))
                .cacheControl(CacheControl.noStore())
                .body(data.getData());
    }

    /**
     * 导入本地文件替换 VPK 内已有条目。
     *
     * <p>只写入编辑会话工作区，不立即修改原 VPK；用户点击“保存到 VPK”后才统一重建。
     * 首版仍限定 v1 单卷、已有且内嵌的条目；新增文件、外部卷和批量替换不在本次范围。
     */
    @PostMapping(value = "/edit-session/{sessionId}/binary",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Response<VpkEditFileResponseDTO> replaceBinary(
            @PathVariable("sessionId") String sessionId,
            @RequestParam("path") String path,
            @RequestPart("file") MultipartFile file) throws IOException {
        if (isBlank(sessionId) || isBlank(path)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "会话 ID 和内部路径不能为空");
        }
        if (file == null) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "请选择要替换的文件");
        }
        try (InputStream input = file.getInputStream()) {
            return Response.success(vpkDtoConverter.toEditFileDTO(
                    modVpkContentService.replaceEditFile(sessionId, path, input, file.getSize())));
        }
    }

    /**
     * 把编辑器内容写回会话工作区；此时不修改原 VPK，后续由 commit 统一保存。
     */
    @PutMapping("/edit-session/{sessionId}/text")
    public Response<VpkEditFileResponseDTO> saveEditText(@PathVariable("sessionId") String sessionId,
                                                         @RequestParam("path") String path,
                                                         @RequestBody VpkTextSaveRequestDTO request)
            throws IOException {
        if (isBlank(sessionId) || isBlank(path) || request == null || request.getContent() == null) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "会话、路径或内容不能为空");
        }
        return Response.success(vpkDtoConverter.toEditFileDTO(
                modVpkContentService.writeEditText(sessionId, path, request.getContent(),
                        request.getEncoding(), request.getNewline())));
    }

    /**
     * 把工作区脏文件流式重建回 VPK，备份后原子替换原文件。
     */
    @PostMapping("/edit-session/{sessionId}/commit")
    public Response<VpkCommitResultResponseDTO> commit(@PathVariable("sessionId") String sessionId)
            throws IOException {
        if (isBlank(sessionId)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "会话 ID 不能为空");
        }
        return Response.success(vpkDtoConverter.toCommitResultDTO(
                modVpkContentService.commit(sessionId)));
    }

    /**
     * 把 .nuc 脚本解密后另存为 .nut 源码文件。
     *
     * <p>只读 VPK 或编辑会话工作区，不修改 VPK 本身；目标路径由桌面端保存对话框选择。
     *
     * @return 写入的文件绝对路径；参数缺失返回 0002
     * 异常：路径不是 .nut 或条目不是 .nuc 转 0002，目录不存在转 0002/0001
     * 副作用：覆盖写入目标文件
     */
    @PostMapping("/export-nut")
    public Response<String> exportNut(@RequestBody VpkNutExportRequestDTO request) throws IOException {
        if (request == null || isBlank(request.getFileName()) || isBlank(request.getPath())
                || isBlank(request.getTargetPath())) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(),
                    "文件名、内部路径和导出路径不能为空");
        }
        String addonDir = addonDirResolver.require().toString();
        return Response.success(modVpkContentService.exportNut(addonDir, request.getFileName(),
                request.getSessionId(), request.getPath(), request.getTargetPath()));
    }

    /**
     * 把模型的 LOD0 网格导出为 Wavefront OBJ 文件（Y 轴向上）。
     *
     * <p>只读 VPK 或编辑会话工作区，不修改 VPK 本身；目标路径由桌面端保存对话框选择。
     *
     * @return 写入的文件绝对路径；参数缺失返回 0002
     * 异常：路径不是 .obj、条目不是模型或目录不存在转 0002
     * 副作用：覆盖写入目标文件
     */
    @PostMapping("/export-obj")
    public Response<String> exportObj(@RequestBody VpkObjExportRequestDTO request) throws IOException {
        if (request == null || isBlank(request.getFileName()) || isBlank(request.getPath())
                || isBlank(request.getTargetPath())) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(),
                    "文件名、内部路径和导出路径不能为空");
        }
        String addonDir = addonDirResolver.require().toString();
        return Response.success(modVpkContentService.exportObj(addonDir, request.getFileName(),
                request.getSessionId(), request.getPath(), request.getTargetPath()));
    }

    /**
     * 放弃编辑会话并删除工作区临时目录。
     */
    @DeleteMapping("/edit-session/{sessionId}")
    public Response<Boolean> cancel(@PathVariable("sessionId") String sessionId) {
        if (isBlank(sessionId)) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(), "会话 ID 不能为空");
        }
        modVpkContentService.cancel(sessionId);
        return Response.success(true);
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** 二进制模型数据响应：不缓存，避免替换/重新提交后读到旧网格 */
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