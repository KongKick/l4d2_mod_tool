package net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.converter;

/*
 * 层次：AI Agent 本地工具转换器（l4d2_mod_tool-domain）。
 * 职责：把工坊领域值对象转换为 MCP 返回 DTO，统一做列表条数上限截断、描述截断与时间格式化，
 *      避免工坊接口返回的大段 HTML 描述或超长合集撑爆模型上下文。
 */

import net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj.McpWorkshopDetail;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj.McpWorkshopExtras;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj.McpWorkshopGroup;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj.McpWorkshopItem;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj.McpWorkshopList;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj.McpWorkshopListItem;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj.McpWorkshopParseResult;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj.McpWorkshopUpdateTimeEntry;
import net.kick.bis.domain.agent.service.armory.mcp.server.workshopMcpService.valobj.McpWorkshopUpdateTimes;
import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailExtras;
import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailView;
import net.kick.bis.domain.workshop.model.valobj.WorkshopGroup;
import net.kick.bis.domain.workshop.model.valobj.WorkshopItem;
import net.kick.bis.domain.workshop.model.valobj.WorkshopList;
import net.kick.bis.domain.workshop.model.valobj.WorkshopListItem;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 工坊 MCP 转换器。
 */
public final class WorkshopMcpConverter {

    /** 解析输入时最多返回的分组数 */
    private static final int MAX_GROUPS = 30;
    /** 分组/详情中 items 最多返回的条数 */
    private static final int MAX_GROUP_ITEMS = 50;
    /** 详情中 items 最多返回的条数（详情页主内容，略宽于解析分组） */
    private static final int MAX_DETAIL_ITEMS = 60;
    /** 浏览列表单次最多返回的条数 */
    private static final int MAX_LIST_ITEMS = 50;
    /** 图集最多返回的 URL 数 */
    private static final int MAX_PREVIEWS = 30;
    /** 标签最多返回的个数 */
    private static final int MAX_TAGS = 50;
    /** 解析/浏览场景下单条描述的截断长度 */
    private static final int MAX_DESC_BRIEF = 800;
    /** 详情/增强信息场景下描述的截断长度 */
    private static final int MAX_DESC_FULL = 2000;

    private WorkshopMcpConverter() {
    }

    /**
     * 解析结果列表 → MCP 解析结果。
     */
    public static McpWorkshopParseResult toParseResult(List<WorkshopGroup> sources) {
        List<WorkshopGroup> safe = sources == null ? List.of() : sources;
        List<McpWorkshopGroup> groups = new ArrayList<>();
        for (WorkshopGroup source : safe) {
            if (source == null) {
                continue;
            }
            if (groups.size() >= MAX_GROUPS) {
                break;
            }
            groups.add(toGroup(source));
        }
        return McpWorkshopParseResult.builder()
                .groups(groups)
                .groupsTotal(safe.size())
                .groupsTruncated(safe.size() > groups.size())
                .build();
    }

    /**
     * 领域分组 → MCP 分组。
     */
    private static McpWorkshopGroup toGroup(WorkshopGroup source) {
        List<WorkshopItem> rawItems = source.getItems() == null ? List.of() : source.getItems();
        List<McpWorkshopItem> items = limitItems(rawItems, MAX_GROUP_ITEMS, MAX_DESC_BRIEF);
        return McpWorkshopGroup.builder()
                .rootId(source.getRootId())
                .main(toItem(source.getMain(), MAX_DESC_BRIEF))
                .items(items)
                .itemsTotal(rawItems.size())
                .itemsTruncated(rawItems.size() > items.size())
                .downloadableCount(source.getDownloadableCount())
                .build();
    }

    /**
     * 领域浏览列表 → MCP 浏览列表。
     */
    public static McpWorkshopList toList(WorkshopList source, int page) {
        List<WorkshopListItem> rawItems = source == null || source.getItems() == null ? List.of() : source.getItems();
        List<McpWorkshopListItem> items = new ArrayList<>();
        for (WorkshopListItem item : rawItems) {
            if (item == null) {
                continue;
            }
            if (items.size() >= MAX_LIST_ITEMS) {
                break;
            }
            items.add(toListItem(item));
        }
        return McpWorkshopList.builder()
                .page(page)
                .total(source == null ? rawItems.size() : source.getTotal())
                .returned(items.size())
                .truncated(rawItems.size() > items.size())
                .items(items)
                .build();
    }

    /**
     * 领域列表卡片 → MCP 列表卡片。
     */
    private static McpWorkshopListItem toListItem(WorkshopListItem source) {
        return McpWorkshopListItem.builder()
                .publishedFileId(source.getPublishedFileId())
                .title(source.getTitle())
                .previewUrl(source.getPreviewUrl())
                .creator(source.getCreator())
                .fileType(source.getFileType())
                .fileTypeDesc(fileTypeDesc(source.getFileType()))
                .views(source.getViews())
                .subscriptions(source.getSubscriptions())
                .favorited(source.getFavorited())
                .tags(copyStrings(source.getTags(), Integer.MAX_VALUE))
                .build();
    }

    /**
     * 领域详情 → MCP 详情。
     */
    public static McpWorkshopDetail toDetail(WorkshopDetailView source) {
        if (source == null) {
            return McpWorkshopDetail.builder().build();
        }
        List<WorkshopItem> rawItems = source.getItems() == null ? List.of() : source.getItems();
        List<McpWorkshopItem> items = limitItems(rawItems, MAX_DETAIL_ITEMS, MAX_DESC_FULL);
        List<String> rawPreviews = source.getPreviews() == null ? List.of() : source.getPreviews();
        List<String> previews = copyStrings(rawPreviews, MAX_PREVIEWS);
        List<String> rawTags = source.getTags() == null ? List.of() : source.getTags();
        List<String> tags = copyStrings(rawTags, MAX_TAGS);
        return McpWorkshopDetail.builder()
                .rootId(source.getRootId())
                .main(toItem(source.getMain(), MAX_DESC_FULL))
                .items(items)
                .itemsTotal(rawItems.size())
                .itemsTruncated(rawItems.size() > items.size())
                .downloadableCount(source.getDownloadableCount())
                .previews(previews)
                .previewsTruncated(rawPreviews.size() > previews.size())
                .tags(tags)
                .tagsTruncated(rawTags.size() > tags.size())
                .build();
    }

    /**
     * 领域增强信息 → MCP 增强信息。
     */
    public static McpWorkshopExtras toExtras(WorkshopDetailExtras source) {
        if (source == null) {
            return McpWorkshopExtras.builder().build();
        }
        List<String> rawPreviews = source.getPreviews() == null ? List.of() : source.getPreviews();
        List<String> previews = copyStrings(rawPreviews, MAX_PREVIEWS);
        List<String> rawTags = source.getTags() == null ? List.of() : source.getTags();
        List<String> tags = copyStrings(rawTags, MAX_TAGS);
        String rawDesc = source.getDescription();
        Long epoch = source.getTimeUpdated();
        return McpWorkshopExtras.builder()
                .previews(previews)
                .previewsTruncated(rawPreviews.size() > previews.size())
                .tags(tags)
                .tagsTruncated(rawTags.size() > tags.size())
                .description(truncate(rawDesc, MAX_DESC_FULL))
                .descriptionTruncated(isTruncated(rawDesc, MAX_DESC_FULL))
                .creator(source.getCreator())
                .timeUpdated(toIso(epoch))
                .timeUpdatedEpochSec(epoch)
                .build();
    }

    /**
     * 远端更新时间 Map → MCP 批量结果（保持请求 ID 顺序，区分查到的与缺失的）。
     */
    public static McpWorkshopUpdateTimes toUpdateTimes(List<String> requestedIds, Map<String, Long> values) {
        List<String> requested = requestedIds == null ? List.of() : requestedIds;
        Map<String, Long> safeValues = values == null ? Map.of() : values;
        List<McpWorkshopUpdateTimeEntry> entries = new ArrayList<>();
        List<String> missingIds = new ArrayList<>();
        for (String id : requested) {
            Long epoch = safeValues.get(id);
            if (epoch == null) {
                missingIds.add(id);
                continue;
            }
            entries.add(McpWorkshopUpdateTimeEntry.builder()
                    .workshopId(id)
                    .timeUpdated(toIso(epoch))
                    .timeUpdatedEpochSec(epoch)
                    .build());
        }
        return McpWorkshopUpdateTimes.builder()
                .requestedCount(requested.size())
                .foundCount(entries.size())
                .entries(entries)
                .missingIds(missingIds)
                .build();
    }

    /**
     * 领域物品 → MCP 物品。
     */
    private static McpWorkshopItem toItem(WorkshopItem source, int maxDesc) {
        if (source == null) {
            return null;
        }
        String rawDesc = source.getDescription();
        Long epoch = source.getTimeUpdated();
        return McpWorkshopItem.builder()
                .publishedFileId(source.getPublishedFileId())
                .title(source.getTitle())
                .filename(source.getFilename())
                .fileSizeBytes(source.getFileSize())
                .fileUrl(source.getFileUrl())
                .previewUrl(source.getPreviewUrl())
                .creator(source.getCreator())
                .fileType(source.getFileType())
                .fileTypeDesc(fileTypeDesc(source.getFileType()))
                .description(truncate(rawDesc, maxDesc))
                .descriptionTruncated(isTruncated(rawDesc, maxDesc))
                .downloadable(source.isDownloadable())
                .timeUpdated(toIso(epoch))
                .timeUpdatedEpochSec(epoch)
                .build();
    }

    private static List<McpWorkshopItem> limitItems(List<WorkshopItem> sources, int maxItems, int maxDesc) {
        List<McpWorkshopItem> result = new ArrayList<>();
        for (WorkshopItem source : sources) {
            if (source == null) {
                continue;
            }
            if (result.size() >= maxItems) {
                break;
            }
            result.add(toItem(source, maxDesc));
        }
        return result;
    }

    private static List<String> copyStrings(List<String> source, int maxItems) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>();
        }
        List<String> result = new ArrayList<>();
        for (String value : source) {
            if (value == null) {
                continue;
            }
            if (result.size() >= maxItems) {
                break;
            }
            result.add(value);
        }
        return result;
    }

    private static String fileTypeDesc(int fileType) {
        return switch (fileType) {
            case 0 -> "社区物品";
            case 2 -> "收藏集";
            default -> "类型 " + fileType;
        };
    }

    private static boolean isTruncated(String text, int maxLength) {
        return text != null && text.length() > maxLength;
    }

    private static String truncate(String text, int maxLength) {
        if (!isTruncated(text, maxLength)) {
            return text;
        }
        return text.substring(0, maxLength) + "…";
    }

    private static String toIso(Long epochSeconds) {
        if (epochSeconds == null) {
            return null;
        }
        try {
            return Instant.ofEpochSecond(epochSeconds).toString();
        } catch (RuntimeException e) {
            return null;
        }
    }
}