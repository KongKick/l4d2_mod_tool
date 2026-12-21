package net.kick.bis.domain.agent.service.armory.mcp.server.serverRegistryMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IServerRegistryService（服务器收藏、最近连接、直连 Steam、A2S 在线状态、配置导入导出）包装成 AI 可调用的 @Tool 方法。
 * 安全：joinGameServer 会调起外部进程打开 Steam 连接、save/delete/import 会写收藏、exportConfigFile 会覆盖目标文件，描述均限定仅在用户明确要求时调用。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 serverRegistryMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.serverRegistryMcpService.converter.ServerMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.serverRegistryMcpService.valobj.McpRecentServer;
import net.kick.bis.domain.agent.service.armory.mcp.server.serverRegistryMcpService.valobj.McpSavedServer;
import net.kick.bis.domain.agent.service.armory.mcp.server.serverRegistryMcpService.valobj.McpServerImportResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.serverRegistryMcpService.valobj.McpServerRegistry;
import net.kick.bis.domain.agent.service.armory.mcp.server.serverRegistryMcpService.valobj.McpServerStatus;
import net.kick.bis.domain.server.model.valobj.RecentServer;
import net.kick.bis.domain.server.model.valobj.SavedServer;
import net.kick.bis.domain.server.model.valobj.ServerImportResult;
import net.kick.bis.domain.server.model.valobj.ServerStatus;
import net.kick.bis.domain.server.model.valobj.ServerStorage;
import net.kick.bis.domain.server.service.IServerRegistryService;
import net.kick.bis.types.enums.ServerSortEnum;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 服务器收藏与状态查询本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "服务器收藏", summary = "管理游戏服务器收藏、状态查询与配置导入导出")
@Service
@RequiredArgsConstructor
public class ServerRegistryMcpService {

    private final IServerRegistryService serverRegistryService;

    /**
     * 查询服务器收藏与最近连接。
     */
    @Tool(name = "getServerRegistry",
            description = "查询收藏的服务器列表（id、名称、地址 host:port、权重、创建/更新时间，最多返回 200 条）以及最近连接记录（最多 10 条，最新在前）。"
                    + "可按 sort=name / createdAt / updatedAt 排序（ascending 默认 true），不传 sort 按权重 weight 降序。"
                    + "只读。用户问『收藏了哪些服务器/最近连过哪些服』或编辑、删除、连接收藏前调用。")
    public McpServerRegistry getServerRegistry(
            @ToolParam(required = false, description = "排序字段：name / createdAt / updatedAt；不传按权重 weight 降序")
            String sort,
            @ToolParam(required = false, description = "排序方向：true 正序，false 倒序；省略为 true（仅传了 sort 时生效）")
            Boolean ascending) {
        ServerStorage storage;
        if (sort == null || sort.isBlank()) {
            storage = serverRegistryService.get();
        } else {
            storage = serverRegistryService.get(ServerSortEnum.fromValue(sort.trim()), ascending == null || ascending);
        }
        log.info("[Tool] getServerRegistry sort={}, servers={}, recent={}", sort,
                storage == null || storage.getServers() == null ? 0 : storage.getServers().size(),
                storage == null || storage.getRecent() == null ? 0 : storage.getRecent().size());
        return ServerMcpConverter.toRegistry(storage);
    }

    /**
     * 新增或编辑收藏。
     */
    @Tool(name = "saveServerFavorite",
            description = "新增或编辑一个收藏服务器：address 必填（host:port 或省略端口，会规范化）；id 不传表示新增（自动生成 UUID），"
                    + "传已有收藏的 id 表示编辑——未传 name 或 weight 时沿用该收藏原值（id 查不到则按新建处理）。"
                    + "写操作：仅在用户明确要求添加/修改服务器收藏时调用。")
    public McpSavedServer saveServerFavorite(
            @ToolParam(description = "服务器地址，如 1.2.3.4:27015 或 example.com（会规范化）")
            String address,
            @ToolParam(required = false, description = "显示名称；新增不传时默认为规范化地址，编辑不传时沿用原名称")
            String name,
            @ToolParam(required = false, description = "要编辑的收藏记录 ID；不传表示新增")
            String id,
            @ToolParam(required = false, description = "排序权重，越大越靠前；新增不传默认 0，编辑不传沿用原值")
            Integer weight) {
        requireNotBlank(address, "address");
        String safeId = id == null || id.isBlank() ? null : id.trim();
        String safeName = name == null || name.isBlank() ? null : name.trim();

        String finalName = safeName;
        Integer finalWeight = weight;
        if (safeId != null) {
            ServerStorage storage = serverRegistryService.get();
            List<SavedServer> servers = storage == null || storage.getServers() == null
                    ? List.of() : storage.getServers();
            SavedServer existing = servers.stream()
                    .filter(Objects::nonNull)
                    .filter(s -> safeId.equals(s.getId()))
                    .findFirst()
                    .orElse(null);
            if (existing != null) {
                if (finalName == null) {
                    finalName = existing.getName();
                }
                if (finalWeight == null) {
                    finalWeight = existing.getWeight();
                }
            }
        }
        if (finalWeight == null) {
            finalWeight = 0;
        }
        SavedServer saved = serverRegistryService.save(SavedServer.builder()
                .id(safeId)
                .name(finalName)
                .address(address.trim())
                .weight(finalWeight)
                .build());
        log.info("[Tool] saveServerFavorite id={}, address={}, weight={}",
                saved == null ? null : saved.getId(), address, finalWeight);
        return ServerMcpConverter.toSavedServer(saved);
    }

    /**
     * 删除收藏。
     */
    @Tool(name = "deleteServerFavorite",
            description = "按 id 删除一个收藏服务器；记录不存在时也成功返回。写操作：仅在用户明确要求删除某个收藏时调用，id 取自 getServerRegistry。")
    public String deleteServerFavorite(
            @ToolParam(description = "收藏记录 ID，取自 getServerRegistry 返回的 servers[].id")
            String id) {
        requireNotBlank(id, "id");
        serverRegistryService.delete(id.trim());
        log.info("[Tool] deleteServerFavorite id={}", id);
        return "已删除收藏服务器：" + id.trim();
    }

    /**
     * 直连服务器（写入最近记录并调起 Steam）。
     */
    @Tool(name = "joinGameServer",
            description = "直连服务器：把服务器地址写入最近连接记录（保留最近 10 条），并启动外部进程打开 Steam 连接（steam://connect/<地址>）。"
                    + "不验证服务器是否在线；如需先确认在线可调用 getServerStatus。副作用：写最近记录并调起 Steam 客户端。"
                    + "仅在用户明确要求『连接/进入这个服务器』时调用。")
    public McpRecentServer joinGameServer(
            @ToolParam(description = "服务器地址，host:port 或 steam://connect/ 形式或省略端口")
            String address,
            @ToolParam(required = false, description = "显示名称；不传或空白时使用规范化地址")
            String name) {
        requireNotBlank(address, "address");
        String safeName = name == null || name.isBlank() ? null : name.trim();
        RecentServer recent = serverRegistryService.join(safeName, address.trim());
        log.info("[Tool] joinGameServer address={}, name={}", address, safeName);
        return ServerMcpConverter.toRecentServer(recent);
    }

    /**
     * 查询服务器在线状态。
     */
    @Tool(name = "getServerStatus",
            description = "查询游戏服务器是否在线（A2S_INFO UDP 查询，1.5 秒超时）：在线返回服务器名称、当前地图、在线人数/最大人数、查询耗时 pingMs；"
                    + "离线返回 online=false 与失败原因。只读网络请求，不修改任何数据。地址非法会报错。")
    public McpServerStatus getServerStatus(
            @ToolParam(description = "服务器地址，host:port（会先规范化）")
            String address) {
        requireNotBlank(address, "address");
        ServerStatus status = serverRegistryService.status(address.trim());
        log.info("[Tool] getServerStatus address={}, online={}", address,
                status == null ? null : status.isOnline());
        return ServerMcpConverter.toStatus(status);
    }

    /**
     * 把收藏导出为 JSON 文本。
     */
    @Tool(name = "exportServerConfig",
            description = "把服务器收藏导出为 JSON 文本（含 version / exportedAt / servers），可整天复制或再用于 importServerConfigText；"
                    + "ids 不传导出全部收藏。只读。")
    public String exportServerConfig(
            @ToolParam(required = false, description = "只导出这些收藏 ID；不传导出全部收藏")
            List<String> ids) {
        List<String> safeIds = normalizeOptionalIds(ids);
        String json = serverRegistryService.exportConfig(safeIds);
        log.info("[Tool] exportServerConfig ids={}, jsonLength={}", safeIds == null ? "all" : safeIds.size(),
                json == null ? 0 : json.length());
        return json;
    }

    /**
     * 从 JSON 文本导入收藏。
     */
    @Tool(name = "importServerConfigText",
            description = "把 JSON 文本导入为服务器收藏（按地址去重：不存在新增、同地址名称/权重不同则更新、一致则跳过），支持导出包对象、"
                    + "只含 servers 数组的对象或裸数组。写操作：仅在用户明确要求导入服务器配置时调用，传入用户提供或确认过的 JSON 文本；非法 JSON 会报错。")
    public McpServerImportResult importServerConfigText(
            @ToolParam(description = "服务器配置 JSON 文本")
            String json) {
        requireNotBlank(json, "json");
        ServerImportResult result = serverRegistryService.importConfigText(json);
        log.info("[Tool] importServerConfigText imported={}, updated={}, skipped={}, failed={}",
                result == null ? null : result.getImported(),
                result == null ? null : result.getUpdated(),
                result == null ? null : result.getSkipped(),
                result == null ? null : result.getFailed());
        return ServerMcpConverter.toImportResult(result);
    }

    /**
     * 从本地 JSON 文件导入收藏。
     */
    @Tool(name = "importServerConfigFile",
            description = "读取本地 .json 配置文件并批量导入服务器收藏（按地址去重）；路径必须是用户提供的文件绝对路径。"
                    + "写操作：仅在用户明确要求从文件导入服务器配置时调用；不移动、不删除源文件。")
    public McpServerImportResult importServerConfigFile(
            @ToolParam(description = "本地 .json 文件绝对路径")
            String path) {
        requireNotBlank(path, "path");
        ServerImportResult result = serverRegistryService.importConfigFile(path.trim());
        log.info("[Tool] importServerConfigFile path={}, imported={}, failed={}", path,
                result == null ? null : result.getImported(),
                result == null ? null : result.getFailed());
        return ServerMcpConverter.toImportResult(result);
    }

    /**
     * 把收藏导出到本地 JSON 文件。
     */
    @Tool(name = "exportServerConfigFile",
            description = "把服务器收藏导出为本地 .json 文件：path 必须是用户明确指定的 .json 绝对路径，父目录需已存在，同名文件会被覆盖；"
                    + "ids 不传导出全部收藏。返回到写入的文件绝对路径。写操作：仅在用户明确要求导出文件并给出路径时调用。")
    public String exportServerConfigFile(
            @ToolParam(description = "目标 .json 文件绝对路径（父目录需已存在，同名文件会被覆盖）")
            String path,
            @ToolParam(required = false, description = "只导出这些收藏 ID；不传导出全部收藏")
            List<String> ids) {
        requireNotBlank(path, "path");
        List<String> safeIds = normalizeOptionalIds(ids);
        String written = serverRegistryService.exportConfigFile(path.trim(), safeIds);
        log.info("[Tool] exportServerConfigFile path={}, written={}, ids={}", path, written,
                safeIds == null ? "all" : safeIds.size());
        return written;
    }

    /** 可选 id 列表：null / 空返回 null（导出全部）；否则去除空白项，仍为空则返回 null。 */
    private static List<String> normalizeOptionalIds(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        List<String> result = new ArrayList<>();
        for (String id : ids) {
            if (id != null && !id.isBlank()) {
                result.add(id.trim());
            }
        }
        return result.isEmpty() ? null : result;
    }

    private static void requireNotBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}