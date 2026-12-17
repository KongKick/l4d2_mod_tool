package net.kick.bis.trigger.http;

/*
 * 文件职责：Mod 冲突检测 HTTP 接口，扫描 addons 根目录与 workshop 下的 VPK，聚合「内部路径重复」冲突组。
 * 所属层：trigger / 接口层。
 * 关键依赖：domain 的 IConflictService（扫描/聚合算法）与 AddonDirResolver（addons 目录解析）。
 * 数据流：GET 请求 → 校验 addons 目录 → IConflictService.check → 映射为 ConflictResultDTO 返回。
 */

import net.kick.bis.api.dto.ConflictResultDTO;
import net.kick.bis.api.dto.ConflictTextPreviewDTO;
import net.kick.bis.api.dto.ConflictTextPreviewRequestDTO;
import net.kick.bis.api.dto.ConflictTextSaveRequestDTO;
import net.kick.bis.api.dto.VpkCommitResultResponseDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.conflict.model.valobj.ConflictResult;
import net.kick.bis.domain.conflict.model.valobj.ConflictTextPreview;
import net.kick.bis.domain.conflict.service.IConflictService;
import net.kick.bis.domain.conflict.service.IConflictTextService;
import net.kick.bis.trigger.http.converter.ConflictDtoConverter;
import net.kick.bis.trigger.http.converter.VpkDtoConverter;
import net.kick.bis.trigger.http.support.AddonDirResolver;
import net.kick.bis.types.enums.ResponseCode;
import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Mod 冲突检测接口。
 *
 * <p>生命周期：Spring 单例 Bean（@RestController）。
 * 线程安全：无本地可变状态；并发检测各自持有独立的局部集合，但会同时大量读取 VPK 与磁盘。
 *
 * <p>持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/conflicts")
public class ConflictController {

    @Autowired
    private IConflictService conflictService;

    @Autowired
    private IConflictTextService conflictTextService;

    @Autowired
    private AddonDirResolver addonDirResolver;

    @Autowired
    private ConflictDtoConverter conflictDtoConverter;

    @Autowired
    private VpkDtoConverter vpkDtoConverter;

    /**
     * 执行冲突检测。
     *
     * @return 冲突结果；未配置 addons 目录返回 0006，目录不存在返回 0002，执行异常返回 UN_ERROR
     * 异常：由全局异常处理器统一转换
     * 副作用：只读磁盘（解析全部 VPK 目录树），不修改文件
     */
    @GetMapping
    public Response<ConflictResultDTO> check() throws IOException {
        Path addonDir = addonDirResolver.require();
        ConflictResult conflictResult = conflictService.check(addonDir);
        return Response.success(conflictDtoConverter.toDTO(conflictResult));
    }

    /**
     * 预览冲突文件中某个 Mod 提供的文本内容。
     *
     * @param request VPK 绝对路径 + VPK 内部相对路径
     * @return 解码后的文本、编码、字节数与行数
     * 异常：路径越界/文件不存在/不是文本返回 0002，VPK 读取失败返回 0007
     * 副作用：只读打开指定 VPK，不修改文件
     */
    @PostMapping("/text-preview")
    public Response<ConflictTextPreviewDTO> textPreview(@RequestBody ConflictTextPreviewRequestDTO request)
            throws IOException {
        Path addonDir = addonDirResolver.require();
        ConflictTextPreview preview = conflictTextService.read(
                addonDir, request.getVpkPath(), request.getFilePath());
        return Response.success(conflictDtoConverter.toTextPreviewDTO(preview));
    }

    /**
     * 保存冲突文件中某个 Mod 的文本修改，写回该 Mod 的 VPK。
     *
     * <p>内部复用 VPK 写时复制编辑会话：按原编码与换行写回工作区后立即提交重建，
     * 提交前自动备份原 VPK；不修改冲突组里的其他 Mod。
     *
     * @param request VPK 绝对路径、VPK 内部相对路径、完整文本、编码标识与换行方式
     * @return 重建结果（文件名、文件数、脏文件数、新体积、备份路径）
     * 异常：参数缺失/路径越界/VPK 不可编辑/写入失败转 0002，IO 失败转 0007
     * 副作用：覆盖写入指定 VPK，并在同目录生成 .bak 备份
     */
    @PostMapping("/text-save")
    public Response<VpkCommitResultResponseDTO> textSave(@RequestBody ConflictTextSaveRequestDTO request)
            throws IOException {
        if (request == null || isBlank(request.getVpkPath()) || isBlank(request.getFilePath())
                || request.getContent() == null) {
            return Response.error(ResponseCode.ILLEGAL_PARAMETER.getCode(),
                    "VPK 路径、文件路径和内容不能为空");
        }
        Path addonDir = addonDirResolver.require();
        return Response.success(vpkDtoConverter.toCommitResultDTO(
                conflictTextService.save(addonDir, request.getVpkPath(), request.getFilePath(),
                        request.getContent(), request.getEncoding(), request.getNewline())));
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
