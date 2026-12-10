package net.kick.bis.domain.workshop.service;

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailExtras;
import net.kick.bis.domain.workshop.model.valobj.WorkshopDetailView;
import net.kick.bis.domain.workshop.model.valobj.WorkshopGroup;
import net.kick.bis.domain.workshop.model.valobj.WorkshopItem;
import net.kick.bis.types.enums.ResponseCode;
import net.kick.bis.types.exception.AppException;
import org.apache.commons.lang3.StringUtils;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 工坊数据源公共编排：输入文本提取、多根条目容错、详情增强信息合并。
 *
 * <p>生命周期：由具体数据源继承，具体实现是 Spring 单例。
 * 线程安全：本类无可变字段；具体实现的 HTTP 客户端需自行保证线程安全。
 *
 * <p>持有的可变状态：无。
 */
@Slf4j
public abstract class AbstractWorkshopDataSource implements IWorkshopDataSource {

    /**
     * 解析输入的链接/ID 列表，逐个抓取工坊条目。
     *
     * @param input 文本，可含多个链接/ID（逗号、分号、空白分隔）
     * @return 每个根条目的分组（含合集子项）
     * @throws IllegalArgumentException 输入中没有任何有效 ID
     * @throws AppException 所有条目都解析失败（0007）
     * 副作用：发起 1 次以上的数据源 HTTP 请求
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
     * 工坊详情：复用解析结果拿可下载项，再补图集/标签/作者/描述。
     *
     * @param id 工坊 ID，必须为 1~20 位数字
     * @return 详情视图；增强信息获取失败时只降级，不影响下载项
     * @throws IllegalArgumentException ID 非法
     * @throws AppException 主条目解析失败或上游错误（0007）
     * 副作用：发起数据源 HTTP 请求
     */
    @Override
    public WorkshopDetailView detailView(String id) {
        if (StringUtils.isBlank(id) || !id.matches("\\d{1,20}")) {
            throw new IllegalArgumentException("请输入有效的工坊 ID");
        }
        WorkshopGroup group = parseRoot(id);

        WorkshopDetailExtras extras = null;
        try {
            extras = detailExtras(id);
        } catch (Exception e) {
            // 图集/标签/描述是增强信息，失败不影响下载
            log.warn("工坊详情增强信息获取失败: {}", id, e);
        }
        if (extras == null) {
            extras = WorkshopDetailExtras.builder().build();
        }

        if (StringUtils.isNotBlank(extras.getCreator())) {
            if (group.getItems() != null) {
                for (WorkshopItem item : group.getItems()) {
                    item.setCreator(extras.getCreator());
                }
            }
            if (group.getMain() != null) {
                group.getMain().setCreator(extras.getCreator());
            }
        }
        if (StringUtils.isNotBlank(extras.getDescription()) && group.getMain() != null) {
            group.getMain().setDescription(extras.getDescription());
        }
        if (extras.getTimeUpdated() != null && group.getMain() != null
                && group.getMain().getTimeUpdated() == null) {
            group.getMain().setTimeUpdated(extras.getTimeUpdated());
        }

        List<String> previews = new ArrayList<>();
        if (extras.getPreviews() != null) {
            for (String preview : extras.getPreviews()) {
                if (StringUtils.isNotBlank(preview) && !previews.contains(preview)) {
                    previews.add(preview);
                }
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
                .tags(extras.getTags() == null ? List.of() : extras.getTags())
                .build();
    }

    /**
     * 从任意文本中提取工坊 ID（去重、保序）。
     *
     * @param input 链接/ID 文本，先做一次 URL 解码
     * @return ID 列表；无有效输入时为空列表
     * 副作用：无（纯字符串处理）
     */
    protected static List<String> extractIds(String input) {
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

    private static String extractId(String part) {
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
                    || host.equals("www.l4d2ws.com")
                    || host.equals("zhrradiant.com")
                    || host.equals("www.zhrradiant.com");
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

    private static String queryValue(String rawQuery, String key) {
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
}
