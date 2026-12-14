package net.kick.bis.domain.vpk.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * VPK 详情补充信息：预览图 + 地图战役/章节。
 *
 * <p>数据来源：{@code VpkDetailReader} 只读打开 VPK，读取内置预览图与 mission 文件。
 * <p>职责边界：只承载详情弹窗额外展示的信息；文件大小、标签、addoninfo 字段仍在 ModEntity 上，
 * 避免与列表解析结果重复维护。
 */
@Getter
@AllArgsConstructor
public final class VpkDetail {

    /** 没有预览图也没有地图信息时的空结果 */
    public static final VpkDetail EMPTY = new VpkDetail(null, false, "", List.of(), null);

    /** 预览图 data URL（image/jpeg、image/png、image/gif）；没有可用图片，或原图过大未编码时为 null */
    private final String previewImage;

    /**
     * 是否存在可读取的预览图字节。
     *
     * <p>native image 没有 AWT/ImageIO，超大图无法在本地缩放成 JPEG，此时 {@link #previewImage}
     * 为 null，但原始图片字节仍可由详情预览接口流式返回。
     */
    private final boolean previewAvailable;

    /** 地图战役名，多个战役用 " / " 连接；非地图或无法解析时为空串 */
    private final String campaign;

    /** 地图章节列表；非地图时为空列表 */
    private final List<MissionChapter> chapters;

    /** 创意工坊或作者提供的相关链接（addoninfo 的 addonURL0），没有时为 null */
    private final String workshopUrl;
}
