package net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService;

import net.kick.bis.domain.agent.service.armory.mcp.server.McpServiceMeta;

/*
 * 层次：AI Agent 本地工具服务（l4d2_mod_tool-domain）。
 * 职责：把 IWorkshopService（创意工坊门面：链接/ID 解析、浏览列表、详情、详情增强、远端更新时间批量查询）包装成 AI 可调用的 @Tool 方法。
 * 数据源：具体走哪个工坊镜像由配置 workshopDataSource 决定（见 ConfigMcpService / WorkshopDataSourceFactory），本服务只面向门面，不直接依赖 IWorkshopDataSource。
 * 安全：所有方法都会发起外部工坊镜像 HTTP 请求，描述限定仅在用户明确要求时调用；所有返回都做条数与描述截断，避免撑爆模型上下文。
 * 挂载：only-one-agent.yaml 的 chat-model.tool-mcp-list 中按 Bean 名 workshopMcpService 配置。
 */

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.converter.WorkshopMcpConverter;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj.McpWorkshopDetail;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj.McpWorkshopExtras;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj.McpWorkshopList;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj.McpWorkshopParseResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj.McpWorkshopUpdateTimes;
import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailExtras;
import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailView;
import net.kick.bis.domain.workshop.model.valobj.WorkshopGroup;
import net.kick.bis.domain.workshop.model.valobj.WorkshopList;
import net.kick.bis.domain.workshop.service.IWorkshopService;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 创意工坊本地工具服务。
 */
@Slf4j
@McpServiceMeta(name = "创意工坊", summary = "解析工坊链接并查询作品详情与更新时间")
@Service
@RequiredArgsConstructor
public class WorkshopMcpService {

    /** 工坊 ID 合法格式：1~20 位纯数字 */
    private static final Pattern WORKSHOP_ID_PATTERN = Pattern.compile("^\\d{1,20}$");
    /** 单次批量查询远端时间的最大 ID 数 */
    private static final int MAX_UPDATE_TIME_IDS = 200;

    private final IWorkshopService workshopService;

    /**
     * 解析工坊链接/ID 文本。
     */
    @Tool(name = "parseWorkshopInput",
            description = "解析一段包含创意工坊链接或 ID 的文本，并按根条目抓取工坊信息（每个根条目一组：main 根物品 + items 合集子项/主物品副本 + downloadableCount）："
                    + "input 支持逗号、分号或空白分隔的多个输入，识别 steamcommunity.com / l4d2ws.com / zhrradiant.com 链接中的 id / workshop-id 参数与纯 1~20 位数字 ID，"
                    + "自动去重并保持顺序；单个条目解析失败会被忽略，全部失败时报错。返回最多 30 组、每组最多 50 个 items，单条描述截断到 800 字符。"
                    + "只读但会发起工坊镜像 HTTP 请求（每 100 个 ID 一批）：仅在用户给出工坊链接/ID 且明确要求解析、查看内容、加入稍后再看或下载前调用；"
                    + "不要让用户粘贴大量无关文本，只传包含链接/ID 的那部分。")
    public McpWorkshopParseResult parseWorkshopInput(
            @ToolParam(description = "包含一个或多个工坊链接/ID 的文本（逗号、分号或空白分隔）")
            String input) {
        requireNotBlank(input, "input");
        List<WorkshopGroup> groups = workshopService.parse(input.trim());
        McpWorkshopParseResult result = WorkshopMcpConverter.toParseResult(groups);
        log.info("[Tool] parseWorkshopInput groupsTotal={}, returned={}, truncated={}",
                result.getGroupsTotal(), result.getGroups().size(), result.isGroupsTruncated());
        return result;
    }

    /**
     * 浏览/搜索工坊列表。
     */
    @Tool(name = "listWorkshopItems",
            description = "按关键词、标签、排序与类型浏览创意工坊列表（返回 page、上游 total、本页条目：工坊 ID、标题、缩略图、作者、类型、浏览/订阅/收藏数、标签；"
                    + "单次最多返回 50 条并带 returned/truncated）。参数：page 从 1 开始（不传按 1）；sort 支持 trend（近期热门，默认）/ recent（最新）/ top（评分最高）/ "
                    + "subs（订阅最多）/ relevance（相关度，配合 query 搜索），未知值回退 trend；fileType 不传默认 \"0\"（物品），\"1\" 为合集，传空串表示不筛选"
                    + "（zhrradiant 数据源会忽略 fileType 并返回全部类型，其条目 fileType 固定为 0）；query 关键词可空；tags 为英文标签列表（如 \"Co-op\"）。"
                    + "只读但会发起工坊镜像 HTTP 请求：仅在用户明确要求搜索/浏览创意工坊内容时调用。")
    public McpWorkshopList listWorkshopItems(
            @ToolParam(required = false, description = "页码，从 1 开始；不传按 1")
            Integer page,
            @ToolParam(required = false, description = "搜索关键词；不传或空白表示不带关键词")
            String query,
            @ToolParam(required = false, description = "排序：trend（默认）/ recent / top / subs / relevance；未知值回退 trend")
            String sort,
            @ToolParam(required = false, description = "类型过滤：\"0\"=物品（不传时默认），\"1\"=合集，空串=不筛选（部分数据源忽略此参数）")
            String fileType,
            @ToolParam(required = false, description = "英文标签列表（如 [\"Co-op\", \"Action\"]）；不传或空表示不带标签")
            List<String> tags) {
        int safePage = Math.max(1, page == null ? 1 : page);
        String safeQuery = query == null ? "" : query.trim();
        String safeSort = sort == null || sort.isBlank() ? "trend" : sort.trim();
        // fileType 未传（null）默认按物品 "0"；显式传空串表示不筛选
        String safeFileType = fileType == null ? "0" : fileType.trim();
        List<String> safeTags = null;
        if (tags != null) {
            List<String> filtered = new ArrayList<>();
            for (String tag : tags) {
                if (tag != null && !tag.isBlank()) {
                    filtered.add(tag.trim());
                }
            }
            if (!filtered.isEmpty()) {
                safeTags = filtered;
            }
        }
        WorkshopList list = workshopService.list(safePage, safeQuery, safeSort, safeFileType, safeTags);
        McpWorkshopList result = WorkshopMcpConverter.toList(list, safePage);
        log.info("[Tool] listWorkshopItems page={}, sort={}, fileType={}, total={}, returned={}",
                safePage, safeSort, safeFileType, result.getTotal(), result.getReturned());
        return result;
    }

    /**
     * 查询工坊物品详情。
     */
    @Tool(name = "getWorkshopDetail",
            description = "查询单个创意工坊物品/合集的详情：解析可下载条目并补充图集、标签、作者、描述，返回 rootId、main（标题、原始文件名、文件大小字节、下载直链、封面、作者、类型、描述、"
                    + "downloadable、timeUpdated）、items（最多 60 条，带 itemsTotal/itemsTruncated）、downloadableCount、previews（最多 30 条）、tags（最多 50 个），"
                    + "单条描述截断到 2000 字符。增强信息获取失败会自动降级，不影响下载项；id 必须为 1~20 位纯数字。"
                    + "只读但会发起 2 次以上工坊镜像 HTTP 请求：仅在用户明确要求查看某个工坊物品详情/描述/下载信息时调用。")
    public McpWorkshopDetail getWorkshopDetail(
            @ToolParam(description = "创意工坊物品/合集 ID（1~20 位纯数字）")
            String id) {
        requireNotBlank(id, "id");
        String safeId = id.trim();
        WorkshopDetailView detail = workshopService.detailView(safeId);
        if (detail == null) {
            throw new IllegalStateException("工坊详情为空：未获取到物品 " + safeId + " 的详情，请稍后重试或确认 ID 是否正确");
        }
        McpWorkshopDetail result = WorkshopMcpConverter.toDetail(detail);
        log.info("[Tool] getWorkshopDetail id={}, itemsTotal={}, returnedItems={}, downloadableCount={}",
                safeId, result.getItemsTotal(), result.getItems().size(), result.getDownloadableCount());
        return result;
    }

    /**
     * 查询工坊物品增强信息。
     */
    @Tool(name = "getWorkshopExtras",
            description = "只查询创意工坊物品的增强信息（不解析可下载条目，少一次 /parse 请求）：返回 previews（图集，最多 30 条）、tags（最多 50 个）、creator、"
                    + "timeUpdated（ISO-8601 与 epoch 秒）、description（截断到 2000 字符）。id 必须为 1~20 位纯数字；上游无数据时返回空字段。"
                    + "只读但会发起 1 次工坊镜像 HTTP 请求：仅在用户只需要工坊图集/标签/作者/描述/远端更新时间，且不需要下载直链时调用。")
    public McpWorkshopExtras getWorkshopExtras(
            @ToolParam(description = "创意工坊物品 ID（1~20 位纯数字）")
            String id) {
        requireNotBlank(id, "id");
        String safeId = id.trim();
        WorkshopDetailExtras extras = workshopService.detailExtras(safeId);
        McpWorkshopExtras result = WorkshopMcpConverter.toExtras(extras);
        log.info("[Tool] getWorkshopExtras id={}, previews={}, tags={}",
                safeId, result.getPreviews().size(), result.getTags().size());
        return result;
    }

    /**
     * 批量查询远端更新时间。
     */
    @Tool(name = "getWorkshopUpdateTimes",
            description = "批量查询指定创意工坊物品在工坊侧的远端最后更新时间：返回 requestedCount、foundCount、entries（每条含 workshopId、ISO-8601 时间与 epoch 秒）"
                    + "与 missingIds（查不到、已下架或数据源不可用，保持请求顺序）。ids 会自动去重（保留首次出现顺序），每个 ID 必须是 1~20 位纯数字，"
                    + "单次最多 200 个。只查询时间，不比较本地下载时间也不修改本地 .meta；检查本机已安装 Mod 是否有更新请优先调用 checkWorkshopUpdates。"
                    + "只读但会发起工坊镜像 HTTP 请求：仅在用户明确要求查询某些工坊 ID 的远端更新时间或核对是否有新版时调用。")
    public McpWorkshopUpdateTimes getWorkshopUpdateTimes(
            @ToolParam(description = "工坊物品 ID 列表（每个为 1~20 位纯数字，自动去重，单次最多 200 个）")
            List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new IllegalArgumentException("ids 不能为空：请传入至少一个 1~20 位纯数字的工坊 ID");
        }
        Set<String> unique = new LinkedHashSet<>();
        for (String raw : ids) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String id = raw.trim();
            if (!WORKSHOP_ID_PATTERN.matcher(id).matches()) {
                throw new IllegalArgumentException("工坊 ID 不合法：" + id + "（应为 1~20 位纯数字）");
            }
            unique.add(id);
        }
        if (unique.isEmpty()) {
            throw new IllegalArgumentException("ids 不能为空：请传入至少一个 1~20 位纯数字的工坊 ID");
        }
        if (unique.size() > MAX_UPDATE_TIME_IDS) {
            throw new IllegalArgumentException("ids 单次最多 " + MAX_UPDATE_TIME_IDS + " 个，当前去重后 "
                    + unique.size() + " 个；请分批查询，检查本机已安装 Mod 更新请调用 checkWorkshopUpdates");
        }
        List<String> requested = new ArrayList<>(unique);
        McpWorkshopUpdateTimes result = WorkshopMcpConverter.toUpdateTimes(requested,
                workshopService.updateTimes(requested));
        log.info("[Tool] getWorkshopUpdateTimes requested={}, found={}, missing={}",
                result.getRequestedCount(), result.getFoundCount(), result.getMissingIds().size());
        return result;
    }

    private static void requireNotBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}