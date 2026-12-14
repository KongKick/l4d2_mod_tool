package net.kick.bis.trigger.http;

/*
 * 文件职责：Mod 管理 HTTP 接口，提供 addons 目录扫描列表、单个/批量启用禁用、外部导入、重命名/删除、隐藏与自定义标签设置。
 * 所属层：trigger / 接口层（Spring MVC Controller），不承载业务规则。
 * 关键依赖：领域层 ModManageService / ModImportService（本类内直接 new）；
 *           domain.tagIndexStore 的 ITagIndexStore（SQLite mod_tag 表）与 addons 目录解析组件 AddonDirResolver。
 * 数据流：请求 DTO → 领域服务扫描/移动 addons 下文件 → 叠加标签索引 → 组装 api.dto 返回统一 Response。
 */

import net.kick.bis.api.dto.BatchOpResultDTO;
import net.kick.bis.api.dto.BatchOpsRequestDTO;
import net.kick.bis.api.dto.ExportZipRequestDTO;
import net.kick.bis.api.dto.ExportZipResultDTO;
import net.kick.bis.api.dto.ImportModsRequestDTO;
import net.kick.bis.api.dto.ModDetailResponseDTO;
import net.kick.bis.api.dto.ModImportResultDTO;
import net.kick.bis.api.dto.ModInfoResponseDTO;
import net.kick.bis.api.dto.MoveModsRequestDTO;
import net.kick.bis.api.dto.MoveModsResultDTO;
import net.kick.bis.api.dto.RenameModRequestDTO;
import net.kick.bis.api.dto.SetModHiddenRequestDTO;
import net.kick.bis.api.dto.SetTagsRequestDTO;
import net.kick.bis.api.dto.ToggleModRequestDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.mod.model.entity.ModEntity;
import net.kick.bis.domain.mod.model.valobj.ModDetail;
import net.kick.bis.domain.mod.service.IModDetailService;
import net.kick.bis.domain.mod.service.IModExportService;
import net.kick.bis.domain.mod.service.IModImportService;
import net.kick.bis.domain.mod.service.IModManageService;
import net.kick.bis.domain.mod.service.ModExportEventHub;
import net.kick.bis.domain.tagIndexStore.service.ITagIndexStore;
import net.kick.bis.domain.vpk.service.support.PreviewImageCodec;
import net.kick.bis.trigger.http.converter.ModDtoConverter;
import net.kick.bis.trigger.http.support.AddonDirResolver;
import net.kick.bis.types.enums.BatchActionEnum;
import net.kick.bis.types.enums.ModSortEnum;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Mod 管理 HTTP 接口：扫描列表、启用/禁用、导入与标签。
 *
 * <p>生命周期：Spring 单例 Bean（@RestController），无请求级状态。
 * 线程安全：本类无可变字段；并发安全性取决于依赖的 IConfigStore / ITagIndexStore 内部实现（SQLite 单连接串行化），
 * 以及领域层对 addons 目录的移动操作（文件移动本身不是事务性操作）。
 *
 * <p>持有的可变状态：无。两个领域服务字段为 final 实例，但其内部无状态。
 */
@RestController
@RequestMapping("/api/v1/mods")
public class ModController {


    @Autowired
    private IModManageService modManageService;

    @Autowired
    private IModDetailService modDetailService;

    @Autowired
    private IModImportService modImportService;

    @Autowired
    private IModExportService modExportService;

    @Autowired
    private ModExportEventHub modExportEventHub;

    @Autowired
    private AddonDirResolver addonDirResolver;

    // TODO(重构): 接口层直接依赖 domain.tagIndexStore 的 ITagIndexStore（SQLite 表），跨层耦合且标签合并逻辑写在 Controller 的 stream 映射里；建议把「读取列表 + 合并标签」下沉为领域/应用服务的一个方法。
    @Autowired
    private ITagIndexStore tagIndexStore;

    @Autowired
    private ModDtoConverter modDtoConverter;

    @Autowired
    private net.kick.bis.domain.mod.service.ModRenameNotifier modRenameNotifier;

    @Autowired
    private net.kick.bis.domain.recycle.service.IRecycleBinService recycleBinService;

    /**
     * 扫描当前配置的 addons 目录，列出根目录/disabled/workshop 三处的 .vpk 并合并自定义标签。
     *
     * @param sort 排序字段：filename / updated / loadOrder；缺省按加载顺序（与界面默认一致）
     * @param asc  是否正序；缺省为正序
     * @return 成功时返回 Mod 列表；未配置 addons 目录返回 0006；扫描异常返回 UN_ERROR
     * 异常：由全局异常处理器统一转换为 Response
     * 副作用：只读磁盘（读取 VPK 元信息）与内存标签索引，不修改任何文件
     */
    @GetMapping
    public Response<List<ModInfoResponseDTO>> list(
            @RequestParam(value = "sort", required = false) String sort,
            @RequestParam(value = "asc", required = false) Boolean asc) {
        String addonDir = addonDirResolver.require().toString();
        ModSortEnum sortField = sort == null || sort.isBlank()
                ? ModSortEnum.LOAD_ORDER
                : ModSortEnum.fromValue(sort);
        List<ModEntity> mods = modManageService.listMods(addonDir, sortField, asc == null || asc);
        return Response.success(modDtoConverter.toModInfoDTOList(mods, tagIndexStore::get));
    }

    /**
     * 取走并清空「上次扫描检测到的外部改名」。
     *
     * <p>扫描时若发现文件系统身份不变但文件名变了，会自动把标签与隐藏状态迁到新名字；
     * 这里把结果返回给前端做一次提示，取走即清空，不会重复提示。
     *
     * @return 改名列表；没有改名时为空列表
     * 副作用：清空内存中的待提示队列
     */
    @GetMapping("/rename-notices")
    public Response<List<net.kick.bis.api.dto.ModRenameNoticeDTO>> renameNotices() {
        List<net.kick.bis.api.dto.ModRenameNoticeDTO> result = new java.util.ArrayList<>();
        for (net.kick.bis.domain.mod.model.valobj.ModRenameNotice notice : modRenameNotifier.drain()) {
            result.add(net.kick.bis.api.dto.ModRenameNoticeDTO.builder()
                    .oldFileName(notice.oldFileName())
                    .newFileName(notice.newFileName())
                    .migrated(notice.migrated())
                    .build());
        }
        return Response.success(result);
    }

    /**
     * 单个 Mod 详情：列表字段 + 预览图 + 地图战役/章节，预览图从 VPK 内按需读取。
     *
     * @param fileName VPK 文件名（仅 base name，不允许路径分隔符）
     * @return 成功返回详情；文件名为空返回 0002；文件不存在或文件名非法返回 0002（由全局处理器转换）
     * 异常：IllegalArgumentException 转 0002，其余异常由全局处理器转换
     * 副作用：只读磁盘（打开 VPK 读取目录树、addoninfo、预览图与 mission 文件），不修改文件
     */
    @GetMapping("/detail")
    public Response<ModDetailResponseDTO> detail(@RequestParam("fileName") String fileName) {
        String addonDir = addonDirResolver.require().toString();
        if (StringUtils.isBlank(fileName)) {
            return Response.error("0002", "文件名为空");
        }
        ModDetail detail = modDetailService.detail(addonDir, fileName);
        return Response.success(modDtoConverter.toModDetailDTO(detail, tagIndexStore.get(fileName)));
    }

    /**
     * 单个 Mod 的原始预览图：详情 JSON 不塞超大 base64，前端按需流式加载。
     *
     * <p>native image 没有 AWT/ImageIO，无法在本地把超大伴随图缩放成 JPEG；
     * 该接口直接返回原始 JPEG/PNG/GIF 字节，浏览器仍可正常展示。
     *
     * @param fileName VPK 文件名（仅 base name，不允许路径分隔符）
     * @return 图片字节与对应 Content-Type；没有预览图时 404
     * 异常：IllegalArgumentException 转 0002，其余异常由全局处理器转换
     * 副作用：只读磁盘（伴随图片或 VPK 内图片条目），不修改文件
     */
    @GetMapping("/preview")
    public ResponseEntity<byte[]> preview(@RequestParam("fileName") String fileName) {
        String addonDir = addonDirResolver.require().toString();
        if (StringUtils.isBlank(fileName)) {
            return ResponseEntity.badRequest().build();
        }
        byte[] data = modDetailService.preview(addonDir, fileName);
        if (data == null || data.length == 0) {
            return ResponseEntity.notFound().build();
        }
        String mime = PreviewImageCodec.detectMime(data);
        MediaType mediaType = mime == null
                ? MediaType.APPLICATION_OCTET_STREAM
                : MediaType.parseMediaType(mime);
        return ResponseEntity.ok()
                .contentType(mediaType)
                .cacheControl(CacheControl.maxAge(10, TimeUnit.MINUTES).cachePublic())
                .body(data);
    }

    /**
     * 启用/禁用单个 Mod：领域层在 addons 根目录与 disabled/ 子目录之间移动 VPK 及其同名伴随文件。
     *
     * @param requestDTO 请求体，fileName 必填且只能是 .vpk 文件名（不允许含路径分隔符）
     * @return 成功返回 true；文件名为空返回 0002；其余失败返回 UN_ERROR（错误码 0002/UN_ERROR 均为业务错误）
     * 异常：IllegalArgumentException 转 0002，其余异常由全局处理器转换
     * 副作用：移动/重命名磁盘文件（含伴随图片、.meta），workshop 下的文件不允许直接启停
     */
    @PostMapping("/toggle")
    public Response<Boolean> toggle(@RequestBody ToggleModRequestDTO requestDTO) throws IOException {
        String addonDir = addonDirResolver.require().toString();
        String fileName = requestDTO == null ? null : requestDTO.getFileName();
        if (StringUtils.isBlank(fileName)) {
            return Response.error("0002", "文件名为空");
        }
        modManageService.toggle(addonDir, fileName);
        return Response.success(true);
    }

    /**
     * 将 workshop 中的 Mod 转移到 addons 根目录（转移后即启用）。
     *
     * @param requestDTO 请求体，fileName 必填且只能是 .vpk 文件名
     * @return 成功返回 true；文件名为空返回 0002；其余失败由全局处理器转换
     * 异常：IllegalArgumentException 转 0002
     * 副作用：移动 VPK、预览图与 .meta 到根目录
     */
    @PostMapping("/transfer")
    public Response<Boolean> transfer(@RequestBody ToggleModRequestDTO requestDTO) throws IOException {
        String addonDir = addonDirResolver.require().toString();
        String fileName = requestDTO == null ? null : requestDTO.getFileName();
        if (StringUtils.isBlank(fileName)) {
            return Response.error("0002", "文件名为空");
        }
        modManageService.transferFromWorkshop(addonDir, fileName);
        return Response.success(true);
    }

    /**
     * 导入外部 Mod 文件到 addons 目录，逐项返回结果（单项失败不影响其余）。
     *
     * @param requestDTO 请求体，paths 为本地文件路径列表（支持 .vpk / .zip，zip 内提取 .vpk）
     * @return 逐项导入结果；未配置目录返回 0006，路径为空返回 0002，整体异常返回 UN_ERROR
     * 异常：由全局异常处理器统一转换
     * 副作用：复制文件到 addons 根目录（复制而非移动，同名跳过），不修改源文件
     */
    @PostMapping("/import")
    public Response<List<ModImportResultDTO>> importMods(@RequestBody ImportModsRequestDTO requestDTO) {
        String addonDir = addonDirResolver.require().toString();
        List<String> paths = requestDTO == null ? null : requestDTO.getPaths();
        if (paths == null || paths.isEmpty()) {
            return Response.error("0002", "导入路径列表为空");
        }
        return Response.success(modDtoConverter.toImportResultDTOList(modImportService.importPaths(addonDir, paths)));
    }

    /**
     * 批量启用/禁用：逐项调用领域层 toggle，单项失败只体现在该条结果中。
     *
     * @param requestDTO 请求体，action 仅允许 enable/disable，fileNames 为 .vpk 文件名列表
     * @return 逐项结果列表；参数不合法返回 0002，整体异常返回 UN_ERROR
     * 异常：由全局异常处理器统一转换
     * 副作用：批量移动磁盘文件（根目录 ↔ disabled/），非原子，中途失败会留下部分已切换状态
     */
    @PostMapping("/batch")
    public Response<List<BatchOpResultDTO>> batch(@RequestBody BatchOpsRequestDTO requestDTO) {
        String addonDir = addonDirResolver.require().toString();
        BatchActionEnum action = requestDTO == null ? null : requestDTO.getAction();
        List<String> fileNames = requestDTO == null ? null : requestDTO.getFileNames();
        if (action == null) {
            return Response.error("0002", "action 只允许 enable/disable");
        }
        if (fileNames == null || fileNames.isEmpty()) {
            return Response.error("0002", "文件名列表为空");
        }
        return Response.success(modDtoConverter.toBatchOpResultDTOList(
                modManageService.batchToggle(addonDir, action == BatchActionEnum.ENABLE, fileNames)));
    }

    /**
     * 导出 ZIP：把选中的 VPK 打包到用户指定路径，可选附带预览图/.meta、可选按标题重命名。
     *
     * @param requestDTO 请求体，fileNames 与 outputPath 必填，includeExtra / renameToTitle 为空按 false 处理
     * @return 输出路径与写入统计；参数不合法返回 0002，写文件失败由全局处理器转 0007
     * 异常：IllegalArgumentException 转 0002，IOException 转 0007
     * 副作用：创建或覆盖 outputPath 指向的 ZIP 文件；不修改、不删除源 Mod
     */
    @PostMapping("/export-zip")
    public Response<ExportZipResultDTO> exportZip(@RequestBody ExportZipRequestDTO requestDTO) throws IOException {
        String addonDir = addonDirResolver.require().toString();
        List<String> fileNames = requestDTO == null ? null : requestDTO.getFileNames();
        String outputPath = requestDTO == null ? null : requestDTO.getOutputPath();
        if (fileNames == null || fileNames.isEmpty()) {
            return Response.error("0002", "导出文件列表为空");
        }
        if (StringUtils.isBlank(outputPath)) {
            return Response.error("0002", "导出路径为空");
        }
        return Response.success(modDtoConverter.toExportZipResultDTO(
                modExportService.exportZip(addonDir, fileNames, outputPath,
                        Boolean.TRUE.equals(requestDTO.getIncludeExtra()),
                        Boolean.TRUE.equals(requestDTO.getRenameToTitle()))));
    }

    /**
     * 订阅导出 ZIP 进度（SSE）。
     *
     * <p>打包多个大 VPK 可能持续数十秒，前端据此渲染进度条；
     * 事件名固定为 progress，data 为 ModExportProgress 的 JSON。
     *
     * @return 永不超时的 SseEmitter；前端断开后自动移除订阅
     * 异常：无（发送失败由事件总线内部处理）
     * 副作用：向订阅者列表新增一条连接
     */
    @GetMapping(value = "/export-zip/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter exportZipStream() {
        return modExportEventHub.subscribe();
    }

    /**
     * 移动 Mod 到指定目录：移动后文件已离开 addons，游戏不再加载，并清理索引与 addonlist 条目。
     *
     * @param requestDTO 请求体，fileNames 与 targetDir 必填
     * @return 成功数与逐项失败说明；参数不合法返回 0002
     * 异常：IllegalArgumentException 转 0002，IOException 转 0007
     * 副作用：移动 VPK 与同名伴随文件到目标目录；清理 SQLite 索引与 addonlist 条目
     */
    @PostMapping("/move")
    public Response<MoveModsResultDTO> move(@RequestBody MoveModsRequestDTO requestDTO) throws IOException {
        String addonDir = addonDirResolver.require().toString();
        List<String> fileNames = requestDTO == null ? null : requestDTO.getFileNames();
        String targetDir = requestDTO == null ? null : requestDTO.getTargetDir();
        if (fileNames == null || fileNames.isEmpty()) {
            return Response.error("0002", "文件名列表为空");
        }
        if (StringUtils.isBlank(targetDir)) {
            return Response.error("0002", "目标目录为空");
        }
        return Response.success(modDtoConverter.toMoveModsResultDTO(
                modManageService.moveToDirectory(addonDir, fileNames, targetDir)));
    }

    /**
     * 删除 Mod：移入回收站，可在回收站恢复；彻底删除由回收站接口负责。
     *
     * <p>创意工坊文件同样允许删除；Steam 仍订阅时可能被自动重新下载。
     *
     * @param requestDTO 请求体，fileName 必填且只能是 .vpk 文件名
     * @return 成功返回 true；文件名为空返回 0002；文件不存在或移动失败由全局处理器转换
     * 异常：IllegalArgumentException 转 0002，IOException 转 0007
     * 副作用：移动磁盘文件到回收站；清理 SQLite 索引与缓存；改写 addonlist.txt
     */
    @PostMapping("/delete")
    public Response<Boolean> delete(@RequestBody ToggleModRequestDTO requestDTO) throws IOException {
        String addonDir = addonDirResolver.require().toString();
        String fileName = requestDTO == null ? null : requestDTO.getFileName();
        if (StringUtils.isBlank(fileName)) {
            return Response.error("0002", "文件名为空");
        }
        recycleBinService.trashMod(addonDir, fileName, requestDTO.getFilePath());
        return Response.success(true);
    }

    /**
     * 重命名 Mod 文件：保持所在目录不变，同步伴随文件、标签索引与 addonlist 条目。
     *
     * @param requestDTO 请求体，fileName / newFileName 必填，均只能是 .vpk 文件名
     * @return 成功返回 true；文件名非法返回 0002；工坊文件或目标重名由全局处理器转 0002
     * 异常：IllegalArgumentException / IllegalStateException 转 0002，IOException 转 0007
     * 副作用：移动磁盘文件；更新标签索引键；改写 addonlist.txt 条目名
     */
    @PostMapping("/rename")
    public Response<Boolean> rename(@RequestBody RenameModRequestDTO requestDTO) throws IOException {
        String addonDir = addonDirResolver.require().toString();
        String fileName = requestDTO == null ? null : requestDTO.getFileName();
        String newFileName = requestDTO == null ? null : requestDTO.getNewFileName();
        if (StringUtils.isBlank(fileName)) {
            return Response.error("0002", "文件名为空");
        }
        if (StringUtils.isBlank(newFileName)) {
            return Response.error("0002", "新文件名为空");
        }
        modManageService.rename(addonDir, fileName, newFileName);
        return Response.success(true);
    }

    /**
     * 隐藏/取消隐藏 Mod：只写本地索引，不改文件名，不影响游戏加载。
     *
     * @param requestDTO 请求体，fileName 必填，hidden 必填
     * @return 成功返回 true；文件名为空、hidden 为空或文件名非法返回 0002
     * 异常：数据库写入失败由全局处理器转换
     * 副作用：写入、恢复或删除 SQLite mod_tag 表中的一行
     */
    @PostMapping("/hidden")
    public Response<Boolean> setHidden(@RequestBody SetModHiddenRequestDTO requestDTO) {
        String fileName = requestDTO == null ? null : requestDTO.getFileName();
        Boolean hidden = requestDTO == null ? null : requestDTO.getHidden();
        if (StringUtils.isBlank(fileName)) {
            return Response.error("0002", "文件名为空");
        }
        if (hidden == null) {
            return Response.error("0002", "hidden 不能为空");
        }
        if (fileName.contains("\\") || fileName.contains("/") || fileName.contains("..")) {
            return Response.error("0002", "非法文件名：" + fileName);
        }
        tagIndexStore.setHidden(fileName, hidden);
        return Response.success(true);
    }

    /**
     * 设置/清除自定义标签：只写标签索引，不改文件名；主标签与副标签都为空时删除该条索引。
     *
     * @param requestDTO 请求体，fileName 必填；primaryTag / secondaryTags 可为空表示清除
     * @return 成功返回 true；文件名为空或含路径穿越字符返回 0002；写索引失败返回 UN_ERROR
     * 异常：由全局异常处理器统一转换
     * 副作用：写入或删除 SQLite mod_tag 表中的一行
     */
    @PostMapping("/tags")
    public Response<Boolean> setTags(@RequestBody SetTagsRequestDTO requestDTO) {
        String fileName = requestDTO == null ? null : requestDTO.getFileName();
        String primaryTag = requestDTO == null ? null : requestDTO.getPrimaryTag();
        List<String> secondaryTags = requestDTO == null ? null : requestDTO.getSecondaryTags();
        if (StringUtils.isBlank(fileName)) {
            return Response.error("0002", "文件名为空");
        }
        // 标签只写索引，绝不改文件名；这里仍校验文件名合法性，防止脏数据污染索引
        if (fileName.contains("\\") || fileName.contains("/") || fileName.contains("..")) {
            return Response.error("0002", "非法文件名：" + fileName);
        }
        tagIndexStore.save(fileName, primaryTag, secondaryTags == null ? List.of() : secondaryTags);
        return Response.success(true);
    }
}
