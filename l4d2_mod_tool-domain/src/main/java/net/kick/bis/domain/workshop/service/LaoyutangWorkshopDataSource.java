package net.kick.bis.domain.workshop.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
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

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 老唐工坊 Bridge 数据源：调用 {@code l4d2-workshop-api.laoyutang.cn} 的 Steam 兼容接口。
 *
 * <p>该来源返回的图片是 Steam CDN 原始地址，前端仍可走本工具的图片代理与优选 IP。
 *
 * <p>生命周期：Spring 单例（@Component），HTTP 客户端由 infrastructure 的 IWorkshopHttpClient 持有。
 * 线程安全：无可变字段；工坊 HTTP 客户端本身线程安全，可并发请求。
 *
 * <p>持有的可变状态：无。
 */
@Slf4j
@Component
public class LaoyutangWorkshopDataSource extends AbstractWorkshopDataSource {

    private static final String BASE = "https://l4d2-workshop-api.laoyutang.cn/v1";
    private static final int BATCH_SIZE = 100;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private IWorkshopHttpClient workshopHttpClient;

    @Override
    public WorkshopDataSourceEnum source() {
        return WorkshopDataSourceEnum.LAOYUTANG;
    }

    /**
     * 工坊浏览列表：按 page/q/sort/tags/filetype 组装查询参数并解析返回条目。
     *
     * @param page     页码，小于 1 时按 1 处理
     * @param query    关键词，可空
     * @param sort     排序，未知值回退 trend
     * @param fileType 文件类型过滤，可空
     * @param tags     标签列表，可空
     * @return 条目列表与总数（上游未给 total 时用条目数）
     * @throws AppException HTTP 非 200 或网络失败（0007）
     * 副作用：发起工坊镜像 HTTP GET
     */
    @Override
    public WorkshopList list(int page, String query, String sort, String fileType, List<String> tags) {
        int safePage = Math.max(1, page);
        String safeSort = switch (sort == null ? "" : sort) {
            case "recent", "top", "subs", "relevance" -> sort;
            default -> "trend";
        };
        StringBuilder url = new StringBuilder(BASE)
                .append("/list?page=").append(safePage)
                .append("&q=").append(encode(query))
                .append("&sort=").append(safeSort);
        if (tags != null && !tags.isEmpty()) {
            url.append("&tags=").append(encode(String.join(",", tags)));
        }
        if (StringUtils.isNotBlank(fileType)) {
            url.append("&filetype=").append(encode(fileType));
        }

        JsonNode root = getJson(url.toString());
        JsonNode response = root.path("response");
        List<WorkshopListItem> items = new ArrayList<>();
        for (JsonNode node : response.path("publishedfiledetails")) {
            List<String> itemTags = new ArrayList<>();
            for (JsonNode tag : node.path("tags")) {
                String name = tag.path("tag").asText("");
                if (StringUtils.isNotBlank(name)) {
                    itemTags.add(name);
                }
            }
            items.add(WorkshopListItem.builder()
                    .publishedFileId(node.path("publishedfileid").asText(""))
                    .title(node.path("title").asText(""))
                    .previewUrl(node.path("preview_url").asText(""))
                    .creator(node.path("creator").asText(""))
                    .fileType(node.path("file_type").asInt(0))
                    .views(node.path("views").asLong(0))
                    .subscriptions(node.path("subscriptions").asLong(0))
                    .favorited(node.path("favorited").asLong(0))
                    .tags(itemTags)
                    .build());
        }
        return WorkshopList.builder()
                .items(items)
                .total(response.path("total").asLong(items.size()))
                .build();
    }

    /** 解析单个根 ID：区分本体与合集子项，只把 result==1 的条目视为可下载 */
    @Override
    public WorkshopGroup parseRoot(String rootId) {
        List<JsonNode> mainNodes = fetchDetails(List.of(rootId));
        JsonNode mainNode = null;
        // 合集本体的 result 可能为 0，但仍是根节点，不能按 result==1 过滤
        for (JsonNode node : mainNodes) {
            if (rootId.equals(node.path("publishedfileid").asText(""))) {
                mainNode = node;
                break;
            }
        }
        if (mainNode == null && !mainNodes.isEmpty()) {
            mainNode = mainNodes.get(0);
        }
        if (mainNode == null) {
            throw new AppException(ResponseCode.IO_ERROR, "未找到该工坊物品（可能已下架或 ID 不存在）");
        }

        WorkshopItem main = toItem(mainNode, rootId);

        // 合集：children 里才是真正可下载的子项
        List<String> childIds = new ArrayList<>();
        for (JsonNode child : mainNode.path("children")) {
            String childId = child.path("publishedfileid").asText("");
            if (StringUtils.isNotBlank(childId) && !childId.equals(rootId)) {
                childIds.add(childId);
            }
        }

        List<WorkshopItem> items = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        items.add(main);
        seen.add(main.getPublishedFileId());

        if (!childIds.isEmpty()) {
            for (JsonNode childNode : fetchDetails(childIds)) {
                if (childNode.path("result").asInt(0) != 1) {
                    continue;
                }
                WorkshopItem item = toItem(childNode, "");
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

    @Override
    public WorkshopDetailExtras detailExtras(String id) {
        JsonNode root = getJson(BASE + "/detail?id=" + id + "&with_previews=1");
        JsonNode details = root.path("response").path("publishedfiledetails");
        if (!details.isArray() || details.isEmpty()) {
            return WorkshopDetailExtras.builder().build();
        }

        JsonNode detail = details.get(0);
        List<String> previews = new ArrayList<>();
        List<String> tags = new ArrayList<>();
        for (JsonNode preview : detail.path("previews")) {
            String url = preview.path("preview_url").asText("");
            if (StringUtils.isNotBlank(url) && !previews.contains(url)) {
                previews.add(url);
            }
        }
        String cover = detail.path("preview_url").asText("");
        if (StringUtils.isNotBlank(cover) && !previews.contains(cover)) {
            previews.add(0, cover);
        }
        for (JsonNode tag : detail.path("tags")) {
            String name = tag.path("tag").asText("");
            if (StringUtils.isNotBlank(name)) {
                tags.add(name);
            }
        }

        return WorkshopDetailExtras.builder()
                .previews(previews)
                .tags(tags)
                .description(detail.path("description").asText(""))
                .creator(detail.path("creator").asText(""))
                .timeUpdated(parseEpoch(detail.path("time_updated")))
                .build();
    }

    /**
     * 批量查询更新时间：使用老唐 /updates?ids=a,b,c 接口，响应只含 ID、result 与 time_updated。
     */
    @Override
    public Map<String, Long> updateTimes(List<String> ids) {
        Map<String, Long> result = new HashMap<>();
        for (int start = 0; start < ids.size(); start += BATCH_SIZE) {
            List<String> batch = ids.subList(start, Math.min(start + BATCH_SIZE, ids.size()));
            JsonNode root = getJson(BASE + "/updates?ids=" + encode(String.join(",", batch)));
            for (JsonNode item : root.path("items")) {
                if (item.path("result").asInt(0) != 1) {
                    continue;
                }
                String id = item.path("publishedfileid").asText("");
                Long timeUpdated = parseEpoch(item.path("time_updated"));
                if (StringUtils.isNotBlank(id) && timeUpdated != null) {
                    result.put(id, timeUpdated);
                }
            }
        }
        return result;
    }

    private JsonNode getJson(String url) {
        try {
            IWorkshopHttpClient.Response response = workshopHttpClient.get(url);
            if (response.statusCode() != 200) {
                throw new AppException(ResponseCode.IO_ERROR,
                        "工坊服务返回 HTTP " + response.statusCode() + "，请稍后重试");
            }
            return objectMapper.readTree(response.body());
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            throw new AppException(ResponseCode.IO_ERROR, "连接工坊服务失败，请检查网络后重试");
        }
    }

    private String encode(String value) {
        return value == null ? "" : URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private List<JsonNode> fetchDetails(List<String> ids) {
        List<JsonNode> result = new ArrayList<>();
        for (int start = 0; start < ids.size(); start += BATCH_SIZE) {
            List<String> batch = ids.subList(start, Math.min(start + BATCH_SIZE, ids.size()));
            result.addAll(fetchBatch(batch));
        }
        return result;
    }

    private List<JsonNode> fetchBatch(List<String> ids) {
        try {
            String body = objectMapper.writeValueAsString(ids);
            IWorkshopHttpClient.Response response = workshopHttpClient.postJson(BASE + "/parse", body);
            if (response.statusCode() != 200) {
                throw new AppException(ResponseCode.IO_ERROR,
                        "工坊服务返回 HTTP " + response.statusCode() + "，请稍后重试");
            }
            JsonNode node = objectMapper.readTree(response.body());
            if (node == null || !node.isArray()) {
                throw new AppException(ResponseCode.IO_ERROR, "工坊服务返回了无法识别的数据");
            }
            List<JsonNode> list = new ArrayList<>();
            node.forEach(list::add);
            return list;
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            throw new AppException(ResponseCode.IO_ERROR, "连接工坊服务失败，请检查网络后重试");
        }
    }

    private WorkshopItem toItem(JsonNode node, String fallbackId) {
        String id = node.path("publishedfileid").asText("");
        if (StringUtils.isBlank(id)) {
            id = fallbackId;
        }
        String fileUrl = node.path("file_url").asText("");
        // 合集本体的 file_url 往往是预览图，只有 result==1 才是真实可下载文件
        boolean downloadable = node.path("result").asInt(0) == 1 && StringUtils.isNotBlank(fileUrl);
        return WorkshopItem.builder()
                .publishedFileId(id)
                .title(node.path("title").asText(""))
                .filename(cleanFilename(node.path("filename").asText("")))
                .fileSize(parseLong(node.path("file_size").asText("0")))
                .fileUrl(fileUrl)
                .previewUrl(node.path("preview_url").asText(""))
                .creator(node.path("creator").asText(""))
                .description(node.path("file_description").asText(""))
                .fileType(node.path("file_type").asInt(0))
                .timeUpdated(parseEpoch(node.path("time_updated")))
                .downloadable(downloadable)
                .build();
    }

    /** 解析 epoch 秒；字段缺失或非法返回 null */
    private Long parseEpoch(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        long value = node.isNumber() ? node.asLong(0) : parseLong(node.asText(""));
        return value > 0 ? value : null;
    }

    private long parseLong(String value) {
        try {
            return Long.parseLong(value.trim());
        } catch (Exception e) {
            return 0L;
        }
    }

    /**
     * 与前端展示一致：去掉包内路径与 myl4d2addons 前缀。
     *
     * @param filename 原始文件名（可能含目录）
     * @return 仅保留文件名并剥离镜像前缀；null 返回空串
     * 副作用：无
     */
    private static String cleanFilename(String filename) {
        if (filename == null) {
            return "";
        }
        String value = filename.replace("\\", "/");
        int index = value.lastIndexOf('/');
        if (index >= 0) {
            value = value.substring(index + 1);
        }
        String lower = value.toLowerCase();
        for (String prefix : List.of("my l4d2addons", "myl4d2addons")) {
            if (lower.startsWith(prefix)) {
                value = value.substring(prefix.length()).stripLeading();
                value = StringUtils.stripStart(value, " _-");
                lower = value.toLowerCase();
            }
        }
        return value;
    }
}
