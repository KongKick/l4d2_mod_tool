package net.kick.bis.domain.workshop.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import net.kick.bis.domain.workshop.adapter.port.IWorkshopHttpClient;
import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailExtras;
import net.kick.bis.domain.workshop.model.valobj.WorkshopGroup;
import net.kick.bis.domain.workshop.model.valobj.WorkshopItem;
import net.kick.bis.domain.workshop.model.valobj.WorkshopList;
import net.kick.bis.domain.workshop.model.valobj.WorkshopListItem;
import net.kick.bis.types.enums.ResponseCode;
import net.kick.bis.types.enums.WorkshopDataSourceEnum;
import net.kick.bis.types.exception.AppException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * zhrradiant 工坊数据源：调用其 WordPress REST API（/query、/detail、/items）。
 *
 * <p>该来源的预览图已经是 {@code accelerator.zhrradiantcos.top} 加速地址，本实现原样保留，
 * 不解析、不还原成 Steam 原始地址；前端据此不会再次套用本工具的图片代理与优选 IP。
 *
 * <p>该接口是第三方 WordPress 插件暴露的接口，不是 Steam 官方稳定 API，因此字段解析全部做空值兜底，
 * 并在详情不可用时及时报错，避免把占位数据当成可下载条目。
 *
 * <p>生命周期：Spring 单例（@Component），HTTP 客户端由 infrastructure 的 IWorkshopHttpClient 持有。
 * 线程安全：无可变字段；工坊 HTTP 客户端本身线程安全，可并发请求。
 *
 * <p>持有的可变状态：无。
 */
@Component
public class ZhrradiantWorkshopDataSource extends AbstractWorkshopDataSource {

    private static final String BASE = "https://zhrradiant.com/wp-json/l4d2-workshop/v1";
    /** 与 zhr 页面默认每页条数保持一致 */
    private static final int PAGE_SIZE = 48;
    /** /items 批量接口的每批上限；与 zhr 的 per_page 默认值一致 */
    private static final int ITEMS_BATCH_SIZE = 50;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private IWorkshopHttpClient workshopHttpClient;

    @Override
    public WorkshopDataSourceEnum source() {
        return WorkshopDataSourceEnum.ZHRRADIANT;
    }

    /**
     * 工坊浏览列表。
     *
     * <p>zhr 的排序值与 Steam 不同：recent/top/subs/relevance 需要映射为
     * mostrecent/toprated/totaluniquesubscribers/textsearch；filetype 该接口不支持，忽略。
     */
    @Override
    public WorkshopList list(int page, String query, String sort, String fileType, List<String> tags) {
        int safePage = Math.max(1, page);
        StringBuilder url = new StringBuilder(BASE)
                .append("/query?page=").append(safePage)
                .append("&num=").append(PAGE_SIZE)
                .append("&search=").append(encode(query))
                .append("&sort=").append(toZhrSort(sort))
                .append("&tags=").append(encode(tags == null ? "" : String.join(",", tags)))
                .append("&excluded_tags=");

        JsonNode root = getJson(url.toString());
        List<WorkshopListItem> items = new ArrayList<>();
        for (JsonNode node : root.path("items")) {
            List<String> itemTags = new ArrayList<>();
            for (JsonNode tag : node.path("tags")) {
                String name = tagName(tag);
                if (StringUtils.isNotBlank(name)) {
                    itemTags.add(name);
                }
            }
            items.add(WorkshopListItem.builder()
                    .publishedFileId(node.path("id").asText(""))
                    .title(trim(node.path("title").asText("")))
                    .previewUrl(node.path("preview").asText(""))
                    .creator(firstNonBlank(node.path("creator_name").asText(""), node.path("creator").asText("")))
                    .fileType(0)
                    .views(node.path("views").asLong(0))
                    .subscriptions(node.path("subscriptions").asLong(0))
                    .favorited(node.path("favorited").asLong(0))
                    .tags(itemTags)
                    .build());
        }
        return WorkshopList.builder()
                .items(items)
                .total(root.path("total").asLong(items.size()))
                .build();
    }

    /**
     * 解析单个根条目：详情接口一次拿到本体、下载直链、合集子项 ID；子项再用 /items 批量补摘要。
     */
    @Override
    public WorkshopGroup parseRoot(String rootId) {
        JsonNode detail = getJson(BASE + "/detail?id=" + encode(rootId));
        if (detail.path("is_fallback").asBoolean(false)) {
            throw new AppException(ResponseCode.IO_ERROR, "未找到该工坊物品（可能已下架或 ID 不存在）");
        }

        WorkshopItem main = toItem(detail, rootId);
        if (StringUtils.isBlank(main.getPublishedFileId())) {
            throw new AppException(ResponseCode.IO_ERROR, "未找到该工坊物品（可能已下架或 ID 不存在）");
        }

        List<String> childIds = childIds(detail, rootId);
        List<WorkshopItem> items = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        items.add(main);
        seen.add(main.getPublishedFileId());

        if (!childIds.isEmpty()) {
            for (WorkshopItem item : fetchItems(childIds)) {
                if (StringUtils.isBlank(item.getPublishedFileId()) || !seen.add(item.getPublishedFileId())) {
                    continue;
                }
                items.add(item);
            }
        }

        int downloadable = (int) items.stream().filter(WorkshopItem::isDownloadable).count();
        return WorkshopGroup.builder()
                .rootId(rootId)
                .main(main)
                .items(items)
                .downloadableCount(downloadable)
                .build();
    }

    /**
     * 详情增强信息：图集只取图片项，视频项跳过；标签兼容字符串与 {tag: "..."} 两种结构。
     */
    @Override
    public WorkshopDetailExtras detailExtras(String id) {
        JsonNode detail = getJson(BASE + "/detail?id=" + encode(id));
        List<String> previews = new ArrayList<>();
        String cover = detail.path("preview").asText("");
        if (StringUtils.isNotBlank(cover)) {
            previews.add(cover);
        }
        for (JsonNode preview : detail.path("previews")) {
            String type = preview.path("type").asText("");
            if (StringUtils.isNotBlank(type) && !"image".equalsIgnoreCase(type)) {
                continue;
            }
            String url = firstNonBlank(preview.path("url").asText(""), preview.path("thumb").asText(""));
            if (StringUtils.isNotBlank(url) && !previews.contains(url)) {
                previews.add(url);
            }
        }

        List<String> tags = new ArrayList<>();
        for (JsonNode tag : detail.path("tags")) {
            String name = tagName(tag);
            if (StringUtils.isNotBlank(name)) {
                tags.add(name);
            }
        }

        return WorkshopDetailExtras.builder()
                .previews(previews)
                .tags(tags)
                .description(detail.path("description").asText(""))
                .creator(firstNonBlank(detail.path("author_name").asText(""), detail.path("creator").asText("")))
                .timeUpdated(parseEpoch(detail.path("time_updated")))
                .build();
    }

    /**
     * 批量查询更新时间：复用 /items 批量接口，响应中的 time_updated 为 epoch 秒。
     */
    @Override
    public Map<String, Long> updateTimes(List<String> ids) {
        Map<String, Long> result = new HashMap<>();
        for (int start = 0; start < ids.size(); start += ITEMS_BATCH_SIZE) {
            List<String> batch = ids.subList(start, Math.min(start + ITEMS_BATCH_SIZE, ids.size()));
            JsonNode root = postJson(BASE + "/items", Map.of("ids", batch));
            for (JsonNode item : root.path("items")) {
                String id = item.path("id").asText("");
                Long timeUpdated = parseEpoch(item.path("time_updated"));
                if (StringUtils.isNotBlank(id) && timeUpdated != null) {
                    result.put(id, timeUpdated);
                }
            }
        }
        return result;
    }

    private List<String> childIds(JsonNode detail, String rootId) {
        Set<String> ids = new LinkedHashSet<>();
        collectIds(detail.path("children_ids"), ids);
        collectIds(detail.path("children"), ids);
        collectIds(detail.path("children_page_items"), ids);
        ids.remove(rootId);
        return new ArrayList<>(ids);
    }

    private void collectIds(JsonNode nodes, Set<String> ids) {
        if (nodes == null || !nodes.isArray()) {
            return;
        }
        for (JsonNode node : nodes) {
            String id = node.isTextual()
                    ? node.asText("")
                    : firstNonBlank(node.path("id").asText(""), node.path("publishedfileid").asText(""));
            if (StringUtils.isNotBlank(id) && id.matches("\\d{1,20}")) {
                ids.add(id);
            }
        }
    }

    private List<WorkshopItem> fetchItems(List<String> ids) {
        List<WorkshopItem> result = new ArrayList<>();
        for (int start = 0; start < ids.size(); start += ITEMS_BATCH_SIZE) {
            List<String> batch = ids.subList(start, Math.min(start + ITEMS_BATCH_SIZE, ids.size()));
            JsonNode root = postJson(BASE + "/items", Map.of("ids", batch));
            for (JsonNode node : root.path("items")) {
                result.add(toSummaryItem(node));
            }
        }
        return result;
    }

    private WorkshopItem toItem(JsonNode node, String fallbackId) {
        String id = firstNonBlank(node.path("id").asText(""), fallbackId);
        boolean collection = node.path("is_collection").asBoolean(false);
        boolean unavailable = node.path("is_unavailable").asBoolean(false)
                || node.path("is_fallback").asBoolean(false);
        String fileUrl = node.path("file_url").asText("");
        return WorkshopItem.builder()
                .publishedFileId(id)
                .title(trim(node.path("title").asText("")))
                .filename(filenameFromUrl(fileUrl))
                .fileSize(parseFileSizeHuman(node.path("file_size_human").asText("")))
                .fileUrl(fileUrl)
                .previewUrl(node.path("preview").asText(""))
                .creator(firstNonBlank(node.path("author_name").asText(""), node.path("creator").asText("")))
                .description(node.path("description").asText(""))
                .fileType(collection ? 2 : 0)
                .timeUpdated(parseEpoch(node.path("time_updated")))
                .downloadable(!collection && !unavailable && isDownloadableUrl(fileUrl))
                .build();
    }

    private WorkshopItem toSummaryItem(JsonNode node) {
        String fileUrl = node.path("file_url").asText("");
        return WorkshopItem.builder()
                .publishedFileId(node.path("id").asText(""))
                .title(trim(node.path("title").asText("")))
                .filename(filenameFromUrl(fileUrl))
                .fileSize(0L)
                .fileUrl(fileUrl)
                .previewUrl(node.path("preview").asText(""))
                .creator("")
                .description("")
                .fileType(0)
                .timeUpdated(parseEpoch(node.path("time_updated")))
                .downloadable(isDownloadableUrl(fileUrl))
                .build();
    }

    /**
     * zhr 的 /items 对合集标签、嵌套合集可能把预览图塞进 file_url；
     * 只有 cdn.steamusercontent.com 才是真正的工坊文件，images.* 必须排除。
     */
    private boolean isDownloadableUrl(String fileUrl) {
        if (StringUtils.isBlank(fileUrl)) {
            return false;
        }
        try {
            URI uri = URI.create(fileUrl);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && "cdn.steamusercontent.com".equalsIgnoreCase(uri.getHost());
        } catch (Exception e) {
            return false;
        }
    }

    private JsonNode getJson(String url) {
        try {
            return readJson(workshopHttpClient.get(url));
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            throw new AppException(ResponseCode.IO_ERROR, "连接工坊服务失败，请检查网络后重试");
        }
    }

    private JsonNode postJson(String url, Object body) {
        try {
            String payload = objectMapper.writeValueAsString(body);
            return readJson(workshopHttpClient.postJson(url, payload));
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            throw new AppException(ResponseCode.IO_ERROR, "连接工坊服务失败，请检查网络后重试");
        }
    }

    private JsonNode readJson(IWorkshopHttpClient.Response response) throws Exception {
        if (response.statusCode() != 200) {
            throw new AppException(ResponseCode.IO_ERROR,
                    "工坊服务返回 HTTP " + response.statusCode() + "，请稍后重试");
        }
        String body = response.body();
        if (body != null && body.startsWith("\uFEFF")) {
            body = body.substring(1);
        }
        JsonNode node = objectMapper.readTree(body);
        if (node == null || node.isNull()) {
            throw new AppException(ResponseCode.IO_ERROR, "工坊服务返回了无法识别的数据");
        }
        return node;
    }

    private String toZhrSort(String sort) {
        return switch (sort == null ? "" : sort) {
            case "recent" -> "mostrecent";
            case "top" -> "toprated";
            case "subs" -> "totaluniquesubscribers";
            case "relevance" -> "textsearch";
            default -> "trend";
        };
    }

    private String tagName(JsonNode tag) {
        if (tag == null) {
            return "";
        }
        return tag.isTextual() ? tag.asText("") : tag.path("tag").asText("");
    }

    private String filenameFromUrl(String fileUrl) {
        if (StringUtils.isBlank(fileUrl)) {
            return "";
        }
        try {
            String path = URI.create(fileUrl).getPath();
            if (StringUtils.isBlank(path)) {
                return "";
            }
            String name = path.substring(path.lastIndexOf('/') + 1);
            int dot = name.lastIndexOf('.');
            if (dot >= 0 && name.substring(dot).matches("\\.[A-Za-z0-9]{1,8}")) {
                return name;
            }
        } catch (Exception ignored) {
            // 文件名只是下载命名的参考，解析失败时交给下载模块回退 .vpk
        }
        return "";
    }

    /** 解析 epoch 秒；字段缺失或非法返回 null */
    private Long parseEpoch(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        long value = node.isNumber() ? node.asLong(0) : parseLongText(node.asText(""));
        return value > 0 ? value : null;
    }

    private long parseLongText(String value) {
        try {
            return Long.parseLong(value == null ? "" : value.trim());
        } catch (Exception e) {
            return 0L;
        }
    }

    /**
     * 把 zhr 的人类可读大小（如 84.39 MB）换算为字节；无法解析时返回 0。
     */
    private long parseFileSizeHuman(String value) {
        if (StringUtils.isBlank(value)) {
            return 0L;
        }
        String text = value.trim().toUpperCase();
        int space = text.indexOf(' ');
        String numberPart = space > 0 ? text.substring(0, space) : text.replaceAll("[A-Z]+$", "");
        String unit = space > 0 ? text.substring(space + 1).trim() : text.substring(numberPart.length()).trim();
        try {
            double number = Double.parseDouble(numberPart.trim());
            long multiplier = switch (unit) {
                case "KB" -> 1024L;
                case "MB" -> 1024L * 1024L;
                case "GB" -> 1024L * 1024L * 1024L;
                case "TB" -> 1024L * 1024L * 1024L * 1024L;
                default -> 1L;
            };
            return (long) (number * multiplier);
        } catch (Exception e) {
            return 0L;
        }
    }

    private String encode(String value) {
        return value == null ? "" : URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private String firstNonBlank(String first, String second) {
        return StringUtils.isNotBlank(first) ? first : (second == null ? "" : second);
    }
}
