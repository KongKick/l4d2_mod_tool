package net.kick.bis.domain.agent.service.armory.mcp.server.watchLaterMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IWatchLaterService（本地「稍后再看」SQLite 快照的增删查清）包装成 AI 可调用的 @Tool 方法。
 * 安全：全部方法只操作本地 SQLite，不发起网络请求；add/remove/clear 为写操作，描述限定仅在用户明确要求时调用。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 watchLaterMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.watchLaterMcpService.converter.WatchLaterMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.watchLaterMcpService.valobj.McpWatchLaterItem;
import net.kick.bis.domain.agent.service.armory.mcp.server.watchLaterMcpService.valobj.McpWatchLaterList;
import net.kick.bis.domain.watchLater.model.valobj.WatchLaterItem;
import net.kick.bis.domain.watchLater.service.IWatchLaterService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 稍后再看本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "稍后再看", summary = "管理稍后再看的 Mod 清单")
@Service
@RequiredArgsConstructor
public class WatchLaterMcpService {

    private final IWatchLaterService watchLaterService;

    /**
     * 查询稍后再看全部条目。
     */
    @Tool(name = "listWatchLater",
            description = "查询本机「稍后再看」列表的全部工坊物品快照（按加入时间倒序，最多返回 200 条并带 total/returned/truncated）："
                    + "返回每个条目的工坊 ID、标题、封面、作者、类型（0 物品 / 2 收藏集）、浏览/订阅/收藏数与加入时间。"
                    + "纯读本地 SQLite，不发起网络请求，也不验证条目是否仍在线。用户问「稍后再看里有什么」时调用。")
    public McpWatchLaterList listWatchLater() {
        List<WatchLaterItem> items = watchLaterService.list();
        McpWatchLaterList result = WatchLaterMcpConverter.toList(items);
        log.info("[Tool] listWatchLater total={}, returned={}", result.getTotal(), result.getReturned());
        return result;
    }

    /**
     * 加入或刷新稍后再看快照。
     */
    @Tool(name = "addToWatchLater",
            description = "把一个创意工坊物品加入本机「稍后再看」（只保存本地 SQLite 快照，不发起网络请求、不下载文件）：publishedFileId 必填且为 1~20 位纯数字；"
                    + "已存在时用本次传入的非空字段刷新快照但保留原加入时间；title 不传/空白时自动记为「工坊 #ID」，"
                    + "previewUrl/creator 不传存空串，fileType 不传按 0（社区物品），views/subscriptions/favorited 不传按 0（负数归零）。"
                    + "若用户发来工坊链接/ID 并希望快照带上完整标题、封面、作者与统计，可先调用 parseWorkshopInput 或 getWorkshopDetail 取字段再传入；"
                    + "只有 ID 时可直接调用。写操作：仅在用户明确要求加入/收藏稍后再看时调用。")
    public McpWatchLaterItem addToWatchLater(
            @ToolParam(description = "创意工坊物品 ID（1~20 位纯数字，例如 1234567890）")
            String publishedFileId,
            @ToolParam(required = false, description = "物品标题；不传或空白时由服务自动记为「工坊 #ID」")
            String title,
            @ToolParam(required = false, description = "缩略图/封面 URL（http/https，可空）")
            String previewUrl,
            @ToolParam(required = false, description = "作者 Steam 昵称（可空）")
            String creator,
            @ToolParam(required = false, description = "物品类型：0=社区物品（默认），2=收藏集")
            Integer fileType,
            @ToolParam(required = false, description = "浏览次数；不传按 0，负数归零")
            Long views,
            @ToolParam(required = false, description = "订阅数；不传按 0，负数归零")
            Long subscriptions,
            @ToolParam(required = false, description = "收藏数；不传按 0，负数归零")
            Long favorited) {
        requireNotBlank(publishedFileId, "publishedFileId");
        WatchLaterItem item = WatchLaterItem.builder()
                .publishedFileId(publishedFileId.trim())
                .title(title)
                .previewUrl(previewUrl)
                .creator(creator)
                .fileType(fileType == null ? 0 : fileType)
                .views(views == null ? 0L : views)
                .subscriptions(subscriptions == null ? 0L : subscriptions)
                .favorited(favorited == null ? 0L : favorited)
                .build();
        WatchLaterItem saved = watchLaterService.add(item);
        log.info("[Tool] addToWatchLater publishedFileId={}, fileType={}", publishedFileId.trim(),
                saved == null ? null : saved.getFileType());
        return WatchLaterMcpConverter.toItem(saved);
    }

    /**
     * 移出稍后再看。
     */
    @Tool(name = "removeFromWatchLater",
            description = "把一个工坊物品从本机「稍后再看」移出（幂等：条目本来不存在也按成功提示返回）；只删本地快照，不删除已下载的 Mod 文件、"
                    + "不影响游戏加载。写操作：仅在用户明确要求把某物品移出稍后再看时调用。")
    public String removeFromWatchLater(
            @ToolParam(description = "要移出的创意工坊物品 ID（1~20 位纯数字）")
            String publishedFileId) {
        requireNotBlank(publishedFileId, "publishedFileId");
        String id = publishedFileId.trim();
        boolean removed = watchLaterService.remove(id);
        log.info("[Tool] removeFromWatchLater publishedFileId={}, result={}", id, removed);
        return "已处理：工坊物品 " + id + " 已不在稍后再看列表中（条目原本不存在也视为成功）。";
    }

    /**
     * 清空稍后再看。
     */
    @Tool(name = "clearWatchLater",
            description = "清空本机「稍后再看」列表的全部条目，返回实际移除的条数；只清空本地稍后再看快照，不删除已下载的 Mod 文件，"
                    + "也不影响配置文件与创意工坊收藏。写操作：仅在用户明确要求清空稍后再看列表时调用。")
    public int clearWatchLater() {
        int removed = watchLaterService.clear();
        log.info("[Tool] clearWatchLater removed={}", removed);
        return removed;
    }

    private static void requireNotBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}