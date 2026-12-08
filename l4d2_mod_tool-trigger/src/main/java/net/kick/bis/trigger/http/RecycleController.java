package net.kick.bis.trigger.http;

/*
 * 文件职责：回收站 HTTP 接口，提供列表、恢复计划、恢复、彻底删除与清空。
 * 所属层：trigger / 接口层（Spring MVC Controller），不承载文件搬运规则。
 * 关键依赖：domain 的 IRecycleBinService、AddonDirResolver 与 RecycleDtoConverter。
 * 数据流：请求 DTO → 领域服务移动/删除条目 → 统一 Response 返回。
 */

import net.kick.bis.api.dto.RecycleIdsRequestDTO;
import net.kick.bis.api.dto.RecycleItemDetailResponseDTO;
import net.kick.bis.api.dto.RecycleItemResponseDTO;
import net.kick.bis.api.dto.RecycleRestorePlanResponseDTO;
import net.kick.bis.api.dto.RecycleRestoreRequestDTO;
import net.kick.bis.api.dto.RecycleRestoreResultResponseDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.cfgStore.service.IConfigStore;
import net.kick.bis.domain.recycle.service.IRecycleBinService;
import net.kick.bis.trigger.http.converter.RecycleDtoConverter;
import net.kick.bis.types.enums.RecycleConflictStrategyEnum;
import net.kick.bis.types.enums.RecycleKindEnum;
import net.kick.bis.types.enums.RecycleSortEnum;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;

/**
 * 回收站接口：两阶段删除的第二层。
 *
 * <p>生命周期：Spring 单例 Bean，无请求级状态。
 * 线程安全：本类无可变字段；条目文件搬运由领域服务按条目独立执行。
 *
 * <p>持有的可变状态：无。
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/recycle")
public class RecycleController {

    @Autowired
    private IRecycleBinService recycleBinService;

    @Autowired
    private RecycleDtoConverter dtoConverter;

    @Autowired
    private IConfigStore configStore;

    /**
     * 列出回收站条目；默认按创建时间倒序。
     *
     * @param kind 类型过滤：mod / snapshot；缺省返回全部
     * @param sort 排序字段：filename / title / createdAt / updatedAt；缺省按创建时间
     * @param asc  是否正序；缺省为倒序（最新入站的在前）
     * @return 条目列表
     * 异常：未知 kind 忽略过滤
     * 副作用：只读索引与目录；保留天数大于 0 时顺带清理过期条目
     */
    @GetMapping
    public Response<List<RecycleItemResponseDTO>> list(
            @RequestParam(value = "kind", required = false) String kind,
            @RequestParam(value = "sort", required = false) String sort,
            @RequestParam(value = "asc", required = false) Boolean asc) {
        RecycleKindEnum filter = kind == null || kind.isBlank() ? null : RecycleKindEnum.fromValue(kind);
        // 打开回收站时顺带清理过期条目；保留天数 <= 0 时不做任何事
        try {
            Integer configured = configStore.get().getRecycleRetentionDays();
            int retentionDays = configured == null ? 0 : configured;
            if (retentionDays > 0) {
                recycleBinService.purgeExpired(retentionDays);
            }
        } catch (Exception e) {
            log.warn("回收站过期清理失败", e);
        }
        return Response.success(dtoConverter.toItemDTOList(
                recycleBinService.list(filter, RecycleSortEnum.fromValue(sort), asc != null && asc)));
    }

    /**
     * 读取单个条目的详情：基础信息 + 清单内的标签、addonlist、快照元数据与文件清单。
     *
     * @param id 条目 ID
     * @return 条目详情
     * 异常：条目不存在或清单损坏时抛 IllegalArgumentException，由全局处理器转为 0002
     * 副作用：只读索引与 manifest.json
     */
    @GetMapping("/{id}")
    public Response<RecycleItemDetailResponseDTO> detail(@PathVariable("id") String id) {
        return Response.success(dtoConverter.toDetailDTO(recycleBinService.detail(id)));
    }

    /**
     * 生成恢复计划：只计算目标位置与冲突，不改动磁盘。
     *
     * @param requestDTO 含 ids 与可选 targetRoot
     * @return 逐条计划与冲突统计；ids 为空返回 0002
     * 异常：IOException 由全局处理器转换为 0007
     * 副作用：只读清单与目标目录
     */
    @PostMapping("/plan")
    public Response<RecycleRestorePlanResponseDTO> plan(@RequestBody RecycleRestoreRequestDTO requestDTO)
            throws IOException {
        List<String> ids = requestDTO == null ? null : requestDTO.getIds();
        if (ids == null || ids.isEmpty()) {
            return Response.error("0002", "未选择任何条目");
        }
        String targetRoot = requestDTO.getTargetRoot();
        return Response.success(dtoConverter.toPlanDTO(recycleBinService.plan(ids, targetRoot)));
    }

    /**
     * 执行恢复：冲突按策略统一处理，逐条独立，已成功的不回滚。
     *
     * @param requestDTO 含 ids、可选 targetRoot 与 strategy（skip / overwrite / rename）
     * @return 恢复统计与逐条消息；ids 为空返回 0002
     * 异常：IOException 转为 0007
     * 副作用：移动磁盘文件；写回标签、隐藏状态与 addonlist 条目；删除条目目录
     */
    @PostMapping("/restore")
    public Response<RecycleRestoreResultResponseDTO> restore(@RequestBody RecycleRestoreRequestDTO requestDTO)
            throws IOException {
        List<String> ids = requestDTO == null ? null : requestDTO.getIds();
        if (ids == null || ids.isEmpty()) {
            return Response.error("0002", "未选择任何条目");
        }
        RecycleConflictStrategyEnum strategy = RecycleConflictStrategyEnum.fromValue(requestDTO.getStrategy());
        return Response.success(dtoConverter.toResultDTO(
                recycleBinService.restore(ids, requestDTO.getTargetRoot(), strategy)));
    }

    /**
     * 彻底删除指定条目：删除条目目录与索引，不可恢复。
     *
     * @param requestDTO 含 ids
     * @return 实际删除数；ids 为空返回 0002
     * 异常：IOException 转为 0007
     * 副作用：永久删除磁盘数据
     */
    @PostMapping("/purge")
    public Response<Integer> purge(@RequestBody RecycleIdsRequestDTO requestDTO) throws IOException {
        List<String> ids = requestDTO == null ? null : requestDTO.getIds();
        if (ids == null || ids.isEmpty()) {
            return Response.error("0002", "未选择任何条目");
        }
        return Response.success(recycleBinService.purge(ids));
    }

    /**
     * 清空回收站：删除全部条目目录与索引。
     *
     * @return 实际删除数
     * 异常：IOException 转为 0007
     * 副作用：永久删除磁盘数据
     */
    @PostMapping("/empty")
    public Response<Integer> empty() throws IOException {
        return Response.success(recycleBinService.purgeAll());
    }
}
