package net.kick.bis.trigger.http;

/*
 * 文件职责：创意工坊 HTTP 接口：浏览列表、详情、链接/ID 解析，以及把可下载条目交给公共下载模块。
 * 所属层：trigger / 接口层，只做参数校验，领域模型与 DTO 的转换交给 WorkshopDtoConverter。
 * 关键依赖：domain.workshop 的 IWorkshopService（访问工坊镜像 API）、
 *          domain.download 的 IDownloadService（公共下载队列）与 AddonDirResolver（addons 目录解析）。
 * 数据流：前端 → 镜像 API 解析出 file_url → 组装 DownloadRequest（source=workshop）提交公共下载队列；
 *         进度与任务列表统一由 /api/v1/downloads 提供，工坊页不再自己维护下载状态。
 */

import net.kick.bis.api.dto.WorkshopDetailViewDTO;
import net.kick.bis.api.dto.WorkshopDownloadRequestDTO;
import net.kick.bis.api.dto.WorkshopListDTO;
import net.kick.bis.api.dto.WorkshopParseRequestDTO;
import net.kick.bis.api.dto.WorkshopParseResultDTO;
import net.kick.bis.api.dto.WorkshopTranslateRequestDTO;
import net.kick.bis.api.dto.WorkshopTranslateResponseDTO;
import net.kick.bis.api.dto.WorkshopUpdateCheckResponseDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.download.service.IDownloadService;
import net.kick.bis.domain.workshop.service.IWorkshopService;
import net.kick.bis.domain.workshop.service.IWorkshopTranslationService;
import net.kick.bis.domain.workshop.service.IWorkshopUpdateService;
import net.kick.bis.trigger.http.converter.WorkshopDtoConverter;
import net.kick.bis.trigger.http.support.AddonDirResolver;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;

/**
 * 创意工坊：浏览、详情与解析，下载交给公共下载模块。
 *
 * <p>生命周期：Spring 单例 Bean。
 * 线程安全：本类无状态；下载状态在 DownloadService 中统一维护。
 *
 * <p>持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/workshop")
public class WorkshopController {

    @Autowired
    private IWorkshopService workshopService;

    @Autowired
    private IDownloadService downloadService;

    @Autowired
    private AddonDirResolver addonDirResolver;

    @Autowired
    private WorkshopDtoConverter dtoConverter;

    @Autowired
    private IWorkshopUpdateService workshopUpdateService;

    @Autowired
    private IWorkshopTranslationService workshopTranslationService;

    /**
     * 工坊浏览列表。
     *
     * @param page     页码，从 1 开始（服务层会兜底）
     * @param q        关键词，可空
     * @param sort     排序，非 trend/recent/top/subs/relevance 时回退 trend
     * @param filetype 文件类型过滤，可空
     * @param tags     逗号分隔标签，前端传入后拆分为列表
     * @return 条目列表与总数；上游失败返回 0007，其他异常返回 UN_ERROR
     * 异常：由全局异常处理器统一转换
     * 副作用：向工坊镜像服务发起 HTTP GET（30 秒超时）
     */
    @GetMapping("/list")
    public Response<WorkshopListDTO> list(@RequestParam(defaultValue = "1") int page,
                                          @RequestParam(required = false) String q,
                                          @RequestParam(defaultValue = "trend") String sort,
                                          @RequestParam(required = false) String filetype,
                                          @RequestParam(required = false) String tags) {
        List<String> tagList = StringUtils.isBlank(tags)
                ? List.of()
                : Arrays.stream(tags.split(",")).map(String::trim).filter(StringUtils::isNotBlank).toList();
        return Response.success(dtoConverter.toListDTO(
                workshopService.list(page, q, sort, filetype, tagList)));
    }

    /**
     * 工坊详情：在解析结果上补充图集、标签、作者与描述。
     *
     * @param id 工坊 ID（仅允许 1~20 位数字）
     * @return 详情视图；ID 非法返回 0002，上游失败返回 0007
     * 异常：IllegalArgumentException 转 0002，AppException（上游失败）透传 0007
     * 副作用：发起 1~2 次工坊镜像 HTTP 请求；增强信息失败只记日志，不影响主结果
     */
    @GetMapping("/detail")
    public Response<WorkshopDetailViewDTO> detail(@RequestParam String id) {
        return Response.success(dtoConverter.toDetailViewDTO(workshopService.detailView(id)));
    }

    /**
     * 翻译工坊标题或描述。
     *
     * <p>翻译服务商、源/目标语言全部来自设置页；失败时返回原文（translated=false），
     * 前端不需要把失败当成接口错误处理。
     *
     * @param requestDTO 含 text
     * @return 翻译结果；text 为空返回 0002
     * 异常：由全局异常处理器统一转换
     * 副作用：可能向第三方翻译服务发起 HTTP 请求
     */
    @PostMapping("/translate")
    public Response<WorkshopTranslateResponseDTO> translate(@RequestBody WorkshopTranslateRequestDTO requestDTO) {
        String text = requestDTO == null ? null : requestDTO.getText();
        if (StringUtils.isBlank(text)) {
            return Response.error("0002", "待翻译文本不能为空");
        }
        return Response.success(dtoConverter.toTranslateDTO(workshopTranslationService.translate(text)));
    }

    /**
     * 解析工坊链接/ID（支持多个，逗号/空白分隔）。
     *
     * @param requestDTO 含 input
     * @return 每个根条目的分组（合集含子项）；输入为空/无有效 ID 返回 0002，上游失败返回 0007
     * 异常：IllegalArgumentException 转 0002，AppException（上游失败）透传 0007
     * 副作用：按 100 个一批调用工坊镜像 /parse 接口（POST）
     */
    @PostMapping("/parse")
    public Response<WorkshopParseResultDTO> parse(@RequestBody WorkshopParseRequestDTO requestDTO) {
        String input = requestDTO == null ? null : requestDTO.getInput();
        if (StringUtils.isBlank(input)) {
            return Response.error("0002", "请输入创意工坊链接或 ID");
        }
        return Response.success(WorkshopParseResultDTO.builder()
                .groups(dtoConverter.toGroupDTOList(workshopService.parse(input)))
                .build());
    }

    /**
     * 立即执行一次 Mod 更新检测。
     *
     * <p>只标记有更新的 Mod，不自动下载；信息存储或更新检测未开启时返回 checked=false。
     *
     * @return 检测结果；未配置 addons 目录、正在检测或上游失败返回 0002
     * 异常：IllegalStateException 转 0002
     * 副作用：读取本地 .meta、请求工坊批量接口、回写 .meta 与上次检查时间
     */
    @PostMapping("/updates/check")
    public Response<WorkshopUpdateCheckResponseDTO> checkUpdates() {
        try {
            return Response.success(dtoConverter.toUpdateCheckDTO(workshopUpdateService.check()));
        } catch (IllegalStateException e) {
            return Response.error("0002", e.getMessage());
        }
    }

    /**
     * 把工坊可下载条目提交到公共下载队列。
     *
     * @param requestDTO 含 items，非 http(s) 链接或无 fileUrl 的条目会被服务层静默跳过
     * @return 任务 ID 列表；未配置 addons 目录返回 0006，无可下载文件返回 0002
     * 异常：由全局异常处理器统一转换
     * 副作用：提交后台下载线程，先写数据目录下的临时文件，完成后移动到 addons 根目录
     */
    @PostMapping("/download")
    public Response<List<String>> download(@RequestBody WorkshopDownloadRequestDTO requestDTO) {
        String addonDir = addonDirResolver.require().toString();
        List<String> taskIds = downloadService.start(
                dtoConverter.toDownloadRequests(requestDTO == null ? null : requestDTO.getItems(), addonDir));
        if (taskIds.isEmpty()) {
            return Response.error("0002", "没有可下载的文件");
        }
        return Response.success(taskIds);
    }
}
