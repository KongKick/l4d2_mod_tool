package net.kick.bis.trigger.http;

/*
 * 文件职责：Mod 快照 HTTP 接口，支持列表、创建（filename/full）、改名、删除（移入回收站）、恢复预览与执行恢复。
 * 所属层：trigger / 接口层。
 * 关键依赖：domain 层 ISnapshotService（清单、payload.zip、SHA-256 校验、文件搬移）与 AddonDirResolver。
 * 数据流：请求 DTO → 校验 addons 目录 → ISnapshotService 读写数据目录下的 snapshots/<id>/ →
 *         返回 SnapshotSummaryDTO / SnapshotRestorePlanDTO / SnapshotRestoreResultDTO。
 */

import net.kick.bis.api.dto.CreateSnapshotRequestDTO;
import net.kick.bis.api.dto.SnapshotIdRequestDTO;
import net.kick.bis.api.dto.SnapshotRestorePlanDTO;
import net.kick.bis.api.dto.SnapshotRestoreResultDTO;
import net.kick.bis.api.dto.SnapshotSummaryDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotSummary;
import net.kick.bis.domain.snapshot.service.ISnapshotService;
import net.kick.bis.domain.snapshot.service.SnapshotEventHub;
import net.kick.bis.trigger.http.converter.SnapshotDtoConverter;
import net.kick.bis.trigger.http.support.AddonDirResolver;
import net.kick.bis.types.enums.SnapshotSortEnum;
import net.kick.bis.types.enums.SnapshotTypeEnum;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Mod 快照接口：列表 / 创建 / 改名 / 删除 / 恢复预览 / 执行恢复。
 *
 * <p>生命周期：Spring 单例 Bean；SnapshotService 亦为单例，快照数据全部落在磁盘。
 * 线程安全：本类无状态；但快照创建/恢复会移动 addons 下文件，两个请求并发执行会互相干扰（服务层未加锁）。
 *
 * <p>持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/snapshots")
public class SnapshotController {

    @Autowired
    private ISnapshotService snapshotService;

    @Autowired
    private AddonDirResolver addonDirResolver;

    @Autowired
    private SnapshotDtoConverter dtoConverter;

    @Autowired
    private SnapshotEventHub eventHub;

    @Autowired
    private net.kick.bis.domain.recycle.service.IRecycleBinService recycleBinService;

    /**
     * 订阅快照创建进度（SSE）。
     *
     * <p>创建完整备份可能持续数十秒，前端据此渲染进度条；
     * 事件名固定为 progress，data 为 SnapshotProgress 的 JSON。
     *
     * @return 永不超时的 SseEmitter；前端断开后自动移除订阅
     * 异常：无（发送失败由事件总线内部处理）
     * 副作用：向订阅者列表新增一条连接
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() {
        return eventHub.subscribe();
    }

    /**
     * 列出全部快照，并按指定字段与方向排序；损坏的清单以 corrupt=true 返回。
     *
     * @param sort 排序字段：name / createdAt / updatedAt；缺省或未知值按创建时间
     * @param asc  是否正序；缺省为倒序（保持原有行为）
     * @return 快照摘要列表；读取目录失败返回 UN_ERROR
     * 异常：由全局异常处理器统一转换
     * 副作用：只读快照目录并递归统计目录体积
     */
    @GetMapping
    public Response<List<SnapshotSummaryDTO>> list(
            @RequestParam(value = "sort", required = false) String sort,
            @RequestParam(value = "asc", required = false) Boolean asc) {
        return Response.success(dtoConverter.toSummaryDTOList(
                snapshotService.list(SnapshotSortEnum.fromValue(sort), asc != null && asc)));
    }

    /**
     * 创建快照：filename 只记录 VPK 名称，full 额外打包 payload.zip 并记录 SHA-256。
     *
     * @param requestDTO 请求体，type 必填（filename/full），name 可空
     * @return 新快照摘要；addons 目录无效或类型未知返回 0002，其他异常返回 UN_ERROR
     * 异常：由全局异常处理器统一转换
     * 副作用：在快照根目录生成新目录（先写临时目录再原子改名），full 类型会读取并压缩 addons 文件
     */
    @PostMapping
    public Response<SnapshotSummaryDTO> create(@RequestBody CreateSnapshotRequestDTO requestDTO) {
        Path addonDir = addonDirResolver.require();
        if (requestDTO == null || StringUtils.isBlank(requestDTO.getType())) {
            return Response.error("0002", "缺少快照类型");
        }
        SnapshotTypeEnum type = SnapshotTypeEnum.fromValue(requestDTO.getType());
        SnapshotSummary summary = snapshotService.create(addonDir, requestDTO.getName(), type);
        return Response.success(dtoConverter.toSummaryDTO(summary));
    }

    /**
     * 重命名快照（只改 manifest 中的名称，不移动目录）。
     *
     * @param requestDTO 含 id（必填）与 name
     * @return 成功返回 true；id 缺失或名称非法返回 0002
     * 异常：由全局异常处理器统一转换
     * 副作用：覆盖写快照目录下的 manifest.json
     */
    @PostMapping("/rename")
    public Response<Boolean> rename(@RequestBody SnapshotIdRequestDTO requestDTO) {
        if (requestDTO == null || StringUtils.isBlank(requestDTO.getId())) {
            return Response.error("0002", "缺少快照 ID");
        }
        snapshotService.rename(requestDTO.getId(), requestDTO.getName());
        return Response.success(true);
    }

    /**
     * 删除快照：移入回收站，可在回收站恢复。
     *
     * @param requestDTO 含 id
     * @return 成功返回 true；id 缺失或快照不存在返回 0002
     * 异常：由全局异常处理器统一转换
     * 副作用：移动快照目录到回收站（不释放空间）
     */
    @PostMapping("/delete")
    public Response<Boolean> delete(@RequestBody SnapshotIdRequestDTO requestDTO) throws IOException {
        if (requestDTO == null || StringUtils.isBlank(requestDTO.getId())) {
            return Response.error("0002", "缺少快照 ID");
        }
        recycleBinService.trashSnapshot(requestDTO.getId());
        return Response.success(true);
    }

    /**
     * 打开快照根目录（不存在则创建）。
     *
     * @return 成功返回 true；打开失败返回 UN_ERROR
     * 异常：由全局异常处理器统一转换
     * 副作用：创建快照根目录；启动 Windows 资源管理器或其他桌面文件管理器
     */
    // TODO(重构): 在 Controller 里直接调 ProcessBuilder / Desktop 打开目录，把 OS 交互混进了接口层；建议移到本地服务层（或前端用文件路径自行打开），Controller 只负责返回路径。
    @PostMapping("/openDirectory")
    public Response<Boolean> openDirectory() throws IOException {
        Path dir = snapshotService.snapshotRoot();
        Files.createDirectories(dir);
        if (System.getProperty("os.name", "").toLowerCase().contains("win")) {
            new ProcessBuilder("explorer.exe", dir.toString()).start();
        } else {
            java.awt.Desktop.getDesktop().open(dir.toFile());
        }
        return Response.success(true);
    }

    /**
     * 生成恢复预览（只计算，不改动文件）。
     *
     * @param id 快照 ID，路径变量
     * @return 每个文件的操作计划与阻断项；ID 非法/目录无效返回 0002
     * 异常：由全局异常处理器统一转换
     * 副作用：只读（会校验 payload.zip 条目名与现有文件哈希）
     */
    @GetMapping("/{id}/plan")
    public Response<SnapshotRestorePlanDTO> plan(@PathVariable String id) {
        Path addonDir = addonDirResolver.require();
        return Response.success(dtoConverter.toPlanDTO(snapshotService.plan(addonDir, id)));
    }

    /**
     * 执行恢复：先重新生成计划，存在阻断项时拒绝执行。
     *
     * @param id 快照 ID，路径变量
     * @return 恢复结果统计与逐条消息；计划不可执行/ID 非法返回 0002
     * 异常：由全局异常处理器统一转换
     * 副作用：移动/覆盖 addons 下 VPK 与伴随文件，可能还原 addonlist.txt；失败时逆序回滚
     */
    @PostMapping("/{id}/restore")
    public Response<SnapshotRestoreResultDTO> restore(@PathVariable String id) {
        Path addonDir = addonDirResolver.require();
        return Response.success(dtoConverter.toResultDTO(snapshotService.restore(addonDir, id)));
    }
}
