package net.kick.bis.domain.workshop.service;

/*
 * 文件职责：创意工坊数据访问，调用第三方工坊镜像 API 完成链接/ID 解析、浏览列表与详情增强。
 * 所属层：领域服务层（domain.workshop），被 trigger 层 WorkshopController 通过 IWorkshopService 调用。
 * 关键依赖：java.net.http.HttpClient（10 秒连接 / 30 秒请求超时）与 Jackson。
 * 数据流：输入文本 → 提取 1~20 位数字 ID → POST /parse 批量获取详情 → 区分合集子项与可下载项 → 领域模型。
 */

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailView;
import net.kick.bis.domain.workshop.model.valobj.WorkshopGroup;
import net.kick.bis.domain.workshop.model.valobj.WorkshopItem;
import net.kick.bis.domain.workshop.model.valobj.WorkshopList;
import net.kick.bis.domain.workshop.model.valobj.WorkshopListItem;
import net.kick.bis.types.enums.ResponseCode;
import net.kick.bis.types.exception.AppException;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 创意工坊解析：调用工坊镜像服务的 /parse 接口拿下载直链。
 * 不合法的链接/ID 会抛 IllegalArgumentException，网络或上游错误抛 AppException（0007）。
 *
 * <p>生命周期：Spring 单例（@Service），构造器注入 ObjectMapper，内部持有可复用的 HttpClient。
 * 线程安全：无可变字段；HttpClient 本身线程安全，可并发请求。
 *
 * <p>持有的可变状态：无。
 */
@Slf4j
@Service
public class WorkshopService implements IWorkshopService {

    // TODO(重构): 常量名是 PRIMARY_BASE 但实现里没有任何备用镜像或降级逻辑，第三方地址硬编码在代码中，换域名/加备用源都要改代码；建议抽成配置并实现多源回退。
    private static final String PRIMARY_BASE = "https://l4d2-workshop-api.laoyutang.cn/v1";
    private static final int BATCH_SIZE = 100;

    @Autowired
    private ObjectMapper objectMapper;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.ALWAYS)
            .build();

    /**
     * 解析输入的链接/ID 列表，逐个抓取工坊条目。
     *
     * @param input 文本，可含多个链接/ID（逗号、分号、空白分隔）
     * @return 每个根条目的分组（含合集子项）
     * @throws IllegalArgumentException 输入中没有任何有效 ID
     * @throws AppException 所有条目都解析失败（0007）
     * 副作用：发起 1 次以上的工坊镜像 HTTP 请求（每 100 个 ID 一批）
     */
    @Override
    public List<WorkshopGroup> parse(String input) {
        List<String> ids = extractIds(input);
        if (ids.isEmpty()) {
            throw new IllegalArgumentException("请输入有效的创意工坊链接或 ID");
        }
        List<WorkshopGroup> groups = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        for (String id : ids) {
            try {
                groups.add(parseRoot(id));
            } catch (Exception e) {
                log.warn("工坊解析失败: {}", id, e);
                failures.add(id + "：" + e.getMessage());
            }
        }
        if (groups.isEmpty()) {
            throw new AppException(ResponseCode.IO_ERROR, "解析失败：" + String.join("；", failures));
        }
        return groups;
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
        StringBuilder url = new StringBuilder(PRIMARY_BASE)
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

    /**
     * 工坊详情：复用解析结果拿可下载项，再补图集/标签/作者。
     *
     * @param id 工坊 ID，必须为 1~20 位数字
     * @return 详情视图；增强信息（图集/标签/描述）获取失败时只降级，不影响下载项
     * @throws IllegalArgumentException ID 非法
     * @throws AppException 主条目解析失败或上游错误（0007）
     * 副作用：发起 2 次以上工坊镜像 HTTP 请求
     */
    @Override
    public WorkshopDetailView detailView(String id) {
        if (StringUtils.isBlank(id) || !id.matches("\\d{1,20}")) {
            throw new IllegalArgumentException("请输入有效的工坊 ID");
        }
        WorkshopGroup group = parseRoot(id);
        List<String> previews = new ArrayList<>();
        List<String> tags = new ArrayList<>();
        String creator = "";
        try {
            JsonNode root = getJson(PRIMARY_BASE + "/detail?id=" + id + "&with_previews=1");
            JsonNode details = root.path("response").path("publishedfiledetails");
            if (details.isArray() && !details.isEmpty()) {
                JsonNode detail = details.get(0);
                creator = detail.path("creator").asText("");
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
                String description = detail.path("description").asText("");
                if (StringUtils.isNotBlank(description) && group.getMain() != null) {
                    group.getMain().setDescription(description);
                }
            }
        } catch (Exception e) {
            // 图集/标签是增强信息，失败不影响下载
            log.warn("工坊详情增强信息获取失败: {}", id, e);
        }

        if (StringUtils.isNotBlank(creator)) {
            for (WorkshopItem item : group.getItems()) {
                item.setCreator(creator);
            }
            if (group.getMain() != null) {
                group.getMain().setCreator(creator);
            }
        }
        if (previews.isEmpty() && group.getMain() != null
                && StringUtils.isNotBlank(group.getMain().getPreviewUrl())) {
            previews.add(group.getMain().getPreviewUrl());
        }

        return WorkshopDetailView.builder()
                .rootId(group.getRootId())
                .main(group.getMain())
                .items(group.getItems())
                .downloadableCount(group.getDownloadableCount())
                .previews(previews)
                .tags(tags)
                .build();
    }

    private JsonNode getJson(String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(30))
                    .header("User-Agent", "L4D2ModTool")
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new AppException(ResponseCode.IO_ERROR, "工坊服务返回 HTTP " + response.statusCode() + "，请稍后重试");
            }
            return objectMapper.readTree(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AppException(ResponseCode.IO_ERROR, "请求被中断");
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            throw new AppException(ResponseCode.IO_ERROR, "连接工坊服务失败，请检查网络后重试");
        }
    }

    private String encode(String value) {
        return value == null ? "" : URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /** 解析单个根 ID：区分本体与合集子项，只把 result==1 的条目视为可下载 */
    private WorkshopGroup parseRoot(String rootId) {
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
            HttpRequest request = HttpRequest.newBuilder(URI.create(PRIMARY_BASE + "/parse"))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "L4D2ModTool")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new AppException(ResponseCode.IO_ERROR, "工坊服务返回 HTTP " + response.statusCode() + "，请稍后重试");
            }
            JsonNode node = objectMapper.readTree(response.body());
            if (node == null || !node.isArray()) {
                throw new AppException(ResponseCode.IO_ERROR, "工坊服务返回了无法识别的数据");
            }
            List<JsonNode> list = new ArrayList<>();
            node.forEach(list::add);
            return list;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AppException(ResponseCode.IO_ERROR, "解析被中断");
        } catch (IllegalArgumentException | AppException e) {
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
                .downloadable(downloadable)
                .build();
    }

    /**
     * 从任意文本中提取工坊 ID（去重、保序）。
     *
     * @param input 链接/ID 文本，先做一次 URL 解码
     * @return ID 列表；无有效输入时为空列表
     * 副作用：无（纯字符串处理）
     */
    List<String> extractIds(String input) {
        String text = input == null ? "" : input.trim();
        if (text.isEmpty()) {
            return List.of();
        }
        try {
            text = URLDecoder.decode(text, StandardCharsets.UTF_8).trim();
        } catch (Exception ignored) {
            // 解码失败就按原始文本继续解析
        }
        Set<String> ids = new LinkedHashSet<>();
        for (String part : text.split("[,，;；\\s]+")) {
            if (part.isBlank()) {
                continue;
            }
            String id = extractId(part);
            if (id != null) {
                ids.add(id);
            }
        }
        return new ArrayList<>(ids);
    }

    private String extractId(String part) {
        if (part.matches("\\d{1,20}")) {
            return part;
        }
        try {
            URI uri = URI.create(part.contains("://") ? part : "https://" + part);
            String host = uri.getHost();
            if (host == null) {
                throw new IllegalArgumentException("无效链接");
            }
            host = host.toLowerCase();
            boolean knownHost = host.equals("steamcommunity.com")
                    || host.equals("www.steamcommunity.com")
                    || host.equals("l4d2ws.com")
                    || host.equals("www.l4d2ws.com");
            if (!knownHost) {
                throw new IllegalArgumentException("无效链接");
            }
            String id = queryValue(uri.getRawQuery(), "id");
            if (id == null) {
                id = queryValue(uri.getRawQuery(), "workshop-id");
            }
            if (id != null && id.matches("\\d{1,20}")) {
                return id;
            }
        } catch (Exception ignored) {
            // 落到统一报错
        }
        throw new IllegalArgumentException("请输入有效的创意工坊链接或 ID");
    }

    private String queryValue(String rawQuery, String key) {
        if (StringUtils.isBlank(rawQuery)) {
            return null;
        }
        for (String pair : rawQuery.split("&")) {
            int index = pair.indexOf('=');
            if (index <= 0) {
                continue;
            }
            if (pair.substring(0, index).equalsIgnoreCase(key)) {
                return pair.substring(index + 1);
            }
        }
        return null;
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
    static String cleanFilename(String filename) {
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
