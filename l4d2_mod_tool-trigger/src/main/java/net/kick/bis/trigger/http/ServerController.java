package net.kick.bis.trigger.http;

/*
 * 文件职责：服务器收藏与直连接口，提供收藏读写/删除、最近连接记录、A2S_INFO 在线状态查询。
 * 所属层：trigger / 接口层。
 * 关键依赖：domain 层 IServerRegistryService（持久化到 SQLite server / recent_server 表、UDP 查询、调起 Steam）。
 * 数据流：请求 DTO → domain 模型 → IServerRegistryService（规范化地址、写库、发 UDP/起进程）→ domain 模型 → api.dto 响应。
 */

import net.kick.bis.api.dto.JoinServerRequestDTO;
import net.kick.bis.api.dto.RecentServerDTO;
import net.kick.bis.api.dto.SavedServerDTO;
import net.kick.bis.api.dto.ServerConfigExportRequestDTO;
import net.kick.bis.api.dto.ServerConfigIdsRequestDTO;
import net.kick.bis.api.dto.ServerConfigPathRequestDTO;
import net.kick.bis.api.dto.ServerConfigTextRequestDTO;
import net.kick.bis.api.dto.ServerImportResultDTO;
import net.kick.bis.api.dto.ServerStatusDTO;
import net.kick.bis.api.dto.ServerStorageDTO;
import net.kick.bis.api.response.Response;
import net.kick.bis.domain.server.model.valobj.RecentServer;
import net.kick.bis.domain.server.model.valobj.SavedServer;
import net.kick.bis.domain.server.model.valobj.ServerStatus;
import net.kick.bis.domain.server.service.IServerRegistryService;
import net.kick.bis.trigger.http.converter.ServerDtoConverter;
import net.kick.bis.types.enums.ServerSortEnum;
import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 服务器收藏 / 直连 / 状态查询接口。
 *
 * <p>生命周期：Spring 单例 Bean。
 * 线程安全：本类无状态；ServerRegistryService 的写操作（save/delete/join）以 synchronized 串行化，
 * get 与 status 可并发。
 *
 * <p>持有的可变状态：无。
 */
@RestController
@RequestMapping("/api/v1/servers")
public class ServerController {

    @Autowired
    private IServerRegistryService serverRegistryService;

    @Autowired
    private ServerDtoConverter dtoConverter;

    /**
     * 读取全部收藏与最近连接；收藏默认按创建时间倒序。
     *
     * @param sort 排序字段：name / createdAt / updatedAt；缺省按创建时间
     * @param asc  是否正序；缺省为倒序（新建的排前面）
     * @return 服务器存储快照；读取失败返回 UN_ERROR
     * 异常：由全局异常处理器统一转换
     * 副作用：只读 server / recent_server 表
     */
    @GetMapping
    public Response<ServerStorageDTO> storage(
            @RequestParam(value = "sort", required = false) String sort,
            @RequestParam(value = "asc", required = false) Boolean asc) {
        return Response.success(dtoConverter.toStorageDTO(
                serverRegistryService.get(ServerSortEnum.fromValue(sort), asc != null && asc)));
    }

    /**
     * 新增或更新一条收藏（address 会先规范化，id 为空时生成新记录）。
     *
     * @param requestDTO 复用 SavedServerDTO 作为请求体：id 可空、address 必填、name/weight 可空
     * @return 保存后的记录；地址/参数非法返回 0002，其他异常返回 UN_ERROR
     * 异常：IllegalArgumentException 转 0002，其余由全局处理器转换
     * 副作用：写入 server 表的一行
     */
    @PostMapping
    public Response<SavedServerDTO> save(@RequestBody SavedServerDTO requestDTO) {
        SavedServer saved = serverRegistryService.save(dtoConverter.toSavedServer(requestDTO));
        return Response.success(dtoConverter.toSavedServerDTO(saved));
    }

    // TODO(重构): 删除只需要一个 id，却复用 SavedServerDTO（与响应 DTO 混用），请求/响应模型边界不清；建议为删除单独定义精简的请求 DTO。
    /**
     * 删除收藏。
     *
     * @param requestDTO 只需 id 字段
     * @return 成功返回 true；id 为空返回 0002；其他异常返回 UN_ERROR
     * 异常：由全局异常处理器统一转换
     * 副作用：删除 server 表中的记录（不存在时静默成功）
     */
    @PostMapping("/delete")
    public Response<Boolean> delete(@RequestBody SavedServerDTO requestDTO) {
        if (requestDTO == null || requestDTO.getId() == null) {
            return Response.error("0002", "缺少服务器 ID");
        }
        serverRegistryService.delete(requestDTO.getId());
        return Response.success(true);
    }

    /**
     * 直连服务器：写入最近连接（最多 10 条）并调起 steam://connect/<address>。
     *
     * @param requestDTO 含 name（可空）与 address（必填）
     * @return 最近连接记录；参数/地址非法返回 0002，调起失败返回 UN_ERROR
     * 异常：IllegalArgumentException 转 0002，其余由全局处理器转换
     * 副作用：写入 recent_server 表并裁剪超出 10 条的旧记录；启动外部进程（Windows 用 rundll32，macOS 用 open，Linux 用 xdg-open）
     */
    @PostMapping("/join")
    public Response<RecentServerDTO> join(@RequestBody JoinServerRequestDTO requestDTO) {
        if (requestDTO == null) {
            return Response.error("0002", "参数为空");
        }
        RecentServer recent = serverRegistryService.join(requestDTO.getName(), requestDTO.getAddress());
        return Response.success(dtoConverter.toRecentServerDTO(recent));
    }

    /**
     * 查询服务器在线状态。
     *
     * @param address 服务器地址（可省略端口，默认 27015）
     * @return 在线时含名称/地图/人数/延迟，离线时 online=false 与 error；地址非法返回 0002
     * 异常：IllegalArgumentException 转 0002；服务层会把查询失败转为 online=false
     * 副作用：向目标发起一次 UDP A2S_INFO 查询（1.5 秒超时），可能重发一次 challenge 请求
     */
    @GetMapping("/status")
    public Response<ServerStatusDTO> status(@RequestParam("address") String address) {
        ServerStatus status = serverRegistryService.status(address);
        return Response.success(dtoConverter.toServerStatusDTO(status));
    }

    /**
     * 导出收藏为 JSON 文本（供前端「复制配置」写入剪贴板）。
     *
     * @return JSON 文本；生成失败返回 UN_ERROR
     * 副作用：只读 server 表
     */
    @GetMapping("/config")
    public Response<String> exportConfig() {
        return Response.success(serverRegistryService.exportConfig());
    }

    /**
     * 导出指定收藏为 JSON 文本（右键「复制选中配置」）。
     *
     * @param requestDTO 含 ids；为空表示导出全部收藏
     * @return JSON 文本；生成失败返回 UN_ERROR
     * 副作用：只读 server 表
     */
    @PostMapping("/config/export-text")
    public Response<String> exportText(@RequestBody ServerConfigIdsRequestDTO requestDTO) {
        return Response.success(serverRegistryService.exportConfig(
                requestDTO == null ? null : requestDTO.getIds()));
    }

    /**
     * 把收藏导出为本地 JSON 文件。
     *
     * @param requestDTO 含 path（必须是 .json）与 ids（为空表示导出全部）
     * @return 写入的文件绝对路径；路径为空返回 0002
     * 异常：IllegalArgumentException 转 0002，其余由全局处理器转换
     * 副作用：覆盖写入目标文件（UTF-8）
     */
    @PostMapping("/config/export")
    public Response<String> exportFile(@RequestBody ServerConfigExportRequestDTO requestDTO) {
        if (requestDTO == null || requestDTO.getPath() == null || requestDTO.getPath().isBlank()) {
            return Response.error("0002", "文件路径不能为空");
        }
        return Response.success(serverRegistryService.exportConfigFile(
                requestDTO.getPath(), requestDTO.getIds()));
    }

    /**
     * 粘贴导入：解析前端传来的 JSON 文本并批量写入收藏。
     *
     * @param requestDTO 含 json（导出包 / servers 对象 / 裸数组均可）
     * @return 新增 / 更新 / 跳过 / 失败 统计；文本为空返回 0002
     * 异常：IllegalArgumentException 转 0002
     * 副作用：写 server 表（按规范化地址去重）
     */
    @PostMapping("/config/import-text")
    public Response<ServerImportResultDTO> importText(@RequestBody ServerConfigTextRequestDTO requestDTO) {
        if (requestDTO == null || requestDTO.getJson() == null || requestDTO.getJson().isBlank()) {
            return Response.error("0002", "配置内容为空");
        }
        return Response.success(dtoConverter.toImportResultDTO(
                serverRegistryService.importConfigText(requestDTO.getJson())));
    }

    /**
     * 文件导入：读取本地 JSON 文件并批量写入收藏。
     *
     * @param requestDTO 含 path（必须是已存在的 .json 文件）
     * @return 新增 / 更新 / 跳过 / 失败 统计；路径为空返回 0002
     * 异常：IllegalArgumentException 转 0002，IOException/非法状态转 0007/0001
     * 副作用：读源文件、写 server 表；不修改源文件
     */
    @PostMapping("/config/import-file")
    public Response<ServerImportResultDTO> importFile(@RequestBody ServerConfigPathRequestDTO requestDTO) {
        if (requestDTO == null || requestDTO.getPath() == null || requestDTO.getPath().isBlank()) {
            return Response.error("0002", "文件路径不能为空");
        }
        return Response.success(dtoConverter.toImportResultDTO(
                serverRegistryService.importConfigFile(requestDTO.getPath())));
    }
}
