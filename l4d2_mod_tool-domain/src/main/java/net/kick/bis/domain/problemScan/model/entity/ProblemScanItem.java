package net.kick.bis.domain.problemScan.model.entity;

/*
 * 文件职责：问题 Mod 排查会话中的一个候选文件条目，是聚合内部的实体。
 * 所属领域：problemScan（问题 Mod 二分查找）。
 * 关键依赖：ModEntity（来源来源）、ModLocationEnum。
 * 被谁调用：ProblemScanSession（聚合根）持有多个列表；ProblemScanService 做文件校验与路径刷新。
 * 数据来源：ProblemScanService 从 ModEntity 转换而来。
 * 结构说明：身份是文件名（小写判重）；可变实体，路径随启停移动更新。
 */

import lombok.EqualsAndHashCode;
import lombok.Getter;
import net.kick.bis.domain.mod.model.entity.ModEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 排查条目实体：二分查找过程中记录的一个 VPK 及其指纹
 *
 * <p>为什么是实体而非值对象：身份是文件名。二分过程中同一个文件会从「候选」移到「被禁用」
 * 再回到「已启用」，路径与所在集合都变了，但仍然是同一个文件。
 * 值对象要求不可变且按属性相等，无法表达这种身份稳定的状态迁移。
 *
 * <p>职责边界：只描述「这个文件当时是什么状态」+ 指纹校验；
 * 集合流转由聚合根 {@link net.kick.bis.domain.problemScan.model.aggregate.ProblemScanSession} 负责。
 *
 * <p>生命周期：随会话创建与删除。非 Spring Bean。
 * <p>线程安全：否（可变实体），只在单次请求内使用。
 * <p>可变状态：path（随启停移动）；name 为身份，创建后不变。
 */
@Getter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public final class ProblemScanItem {

    /** 身份：.vpk 文件名（含扩展名），服务端按小写判重 */
    @EqualsAndHashCode.Include
    private final String name;

    /** 身份的小写形式，用于判重 */
    private final String cacheKey;

    /** 文件当前绝对路径：启用时在 addons 根目录，禁用后在 addons/disabled 下 */
    private String path;

    /** 文件大小，单位：字节；作为「文件未被替换」的弱指纹 */
    private final Long size;

    /** 最后修改时间，epoch 毫秒；作为「文件未被替换」的弱指纹 */
    private final Long lastModified;

    /** Mod 标题（addoninfo.txt 的 addontitle）；取不到时回退为文件名 */
    private final String title;

    /** 一级标签（地图/人物/武器/其他），来自 VPK 自动识别结果 */
    private final String primaryTag;

    /** 二级标签列表，只读副本 */
    private final List<String> secondaryTags;

    /**
     * 创建排查条目。
     *
     * @param name          文件名（含扩展名），作为身份，不能为空
     * @param path          文件绝对路径
     * @param size          文件字节数
     * @param lastModified  最后修改时间
     * @param title         标题
     * @param primaryTag    一级标签
     * @param secondaryTags 二级标签，会被拷贝为只读列表
     */
    public ProblemScanItem(String name, String path, Long size, Long lastModified, String title,
                           String primaryTag, List<String> secondaryTags) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("排查条目文件名不能为空");
        }
        this.name = name;
        this.cacheKey = name.toLowerCase(Locale.ROOT);
        this.path = path;
        this.size = size;
        this.lastModified = lastModified;
        this.title = title == null ? "" : title;
        this.primaryTag = primaryTag == null ? "" : primaryTag;
        this.secondaryTags = secondaryTags == null
                ? List.of()
                : List.copyOf(new ArrayList<>(secondaryTags));
    }

    /**
     * 由 Mod 实体转换。
     *
     * @param mod 已解析的 Mod 实体
     * @return 排查条目
     */
    public static ProblemScanItem fromMod(ModEntity mod) {
        return new ProblemScanItem(mod.getFileName(), mod.getFilePath(), mod.getFileSize(),
                mod.getLastModified(), mod.getDisplayTitle(), mod.getPrimaryTag(), mod.getSecondaryTags());
    }

    /**
     * 更新文件路径（启停移动后调用）。
     *
     * @param path 新的绝对路径
     */
    public void updatePath(String path) {
        this.path = path;
    }

    /**
     * 判断磁盘上的文件是否仍是记录时那一份。
     *
     * <p>大小与修改时间都作为弱指纹；字段为空（历史数据）时视为不校验该维度。
     *
     * @param currentSize         当前文件字节数
     * @param currentLastModified 当前文件最后修改时间
     * @return 未被替换时返回 true
     */
    public boolean stillMatches(long currentSize, long currentLastModified) {
        boolean sizeOk = size == null || size <= 0 || size == currentSize;
        boolean timeOk = lastModified == null || lastModified == currentLastModified;
        return sizeOk && timeOk;
    }

    /** 缓存键（小写文件名） */
    public String getCacheKey() {
        return cacheKey;
    }

    /** 展示用标题：为空时退回文件名 */
    public String getDisplayTitle() {
        return title.isBlank() ? name : title;
    }
}
