package net.kick.bis.domain.mod.model.valobj;

/*
 * 文件职责：VPK 解析结果的值对象，承载 addoninfo 元数据、标签与解析时的文件指纹。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：VpkSummary（VPK 解析器输出）。
 * 被谁调用：ModEntity 持有；ModManageService 判断是否可复用；IModMetaRepository 负责持久化。
 * 数据来源：VpkParser 解析磁盘 VPK。
 * 结构说明：不可变，整体替换而非逐字段修改；相等性按全部字段比较。
 */

import lombok.EqualsAndHashCode;
import lombok.Getter;
import net.kick.bis.domain.vpk.model.valobj.VpkSummary;

import java.util.ArrayList;
import java.util.List;

/**
 * Mod 解析元数据（值对象）
 *
 * <p>为什么是值对象：它没有身份，只有属性。同一个文件被重新解析后得到的是「另一份元数据」，
 * 用新值整体替换旧值即可，不存在“同一份元数据状态变化”的概念。
 *
 * <p>为什么带 parsedSizeBytes / parsedLastModified：这两项是「派生这份结果时」的文件指纹，
 * 用来判断磁盘文件是否仍是当初解析的那一份。它们是结果的一部分，而不是实体的当前状态。
 *
 * <p>生命周期：每次解析或从 mod_meta 表读取时新建。
 * <p>线程安全：不可变（字段 final，标签列表拷贝为只读），可安全共享。
 */
@Getter
@EqualsAndHashCode
public final class ModMeta {

    /** 派生本结果时文件的字节数，单位：字节 */
    private final long parsedSizeBytes;

    /** 派生本结果时文件的最后修改时间，epoch 毫秒 */
    private final long parsedLastModified;

    /** VPK 格式版本（1/2），解析失败为 0 */
    private final int vpkVersion;

    /** VPK 内部文件条目数；解析失败为 -1 */
    private final int fileCount;

    /** 一级标签：地图 / 人物 / 武器 / 其他 */
    private final String primaryTag;

    /** 二级标签：角色名、武器类型、战役名等，只读副本 */
    private final List<String> secondaryTags;

    /** addoninfo.txt 中的 Mod 名称（addontitle），没有则为空串 */
    private final String title;

    /** 作者 */
    private final String author;

    /** 版本 */
    private final String version;

    /** 描述 */
    private final String description;

    /** 解析失败原因；成功时为 null */
    private final String parseError;

    private ModMeta(long parsedSizeBytes, long parsedLastModified, int vpkVersion, int fileCount,
                    String primaryTag, List<String> secondaryTags, String title, String author,
                    String version, String description, String parseError) {
        this.parsedSizeBytes = parsedSizeBytes;
        this.parsedLastModified = parsedLastModified;
        this.vpkVersion = vpkVersion;
        this.fileCount = fileCount;
        this.primaryTag = primaryTag == null ? "" : primaryTag;
        this.secondaryTags = secondaryTags == null
                ? List.of()
                : List.copyOf(new ArrayList<>(secondaryTags));
        this.title = title == null ? "" : title;
        this.author = author == null ? "" : author;
        this.version = version == null ? "" : version;
        this.description = description == null ? "" : description;
        this.parseError = parseError;
    }

    /**
     * 由 VPK 解析结果转换。
     *
     * @param summary           VpkParser 输出
     * @param parsedSizeBytes   解析时文件字节数
     * @param parsedLastModified 解析时文件最后修改时间
     * @return 元数据值对象
     */
    public static ModMeta fromSummary(VpkSummary summary, long parsedSizeBytes, long parsedLastModified) {
        return new ModMeta(parsedSizeBytes, parsedLastModified, summary.getVersion(), summary.getFileCount(),
                summary.getPrimaryTag(), summary.getSecondaryTags(), summary.getTitle(),
                summary.getAuthor(), summary.getVersionTag(), summary.getDesc(), null);
    }

    /**
     * 解析失败时的元数据：显式标记 fileCount=-1，避免每次列表都重试损坏文件。
     *
     * @param parsedSizeBytes    解析时文件字节数
     * @param parsedLastModified 解析时文件最后修改时间
     * @param message            失败原因
     * @return 元数据值对象
     */
    public static ModMeta parseFailed(long parsedSizeBytes, long parsedLastModified, String message) {
        return new ModMeta(parsedSizeBytes, parsedLastModified, 0, -1,
                "其他", List.of(), "", "", "", "", message);
    }

    /**
     * 从持久化记录（mod_meta 表）还原。
     *
     * @param parsedSizeBytes    上次解析时文件字节数
     * @param parsedLastModified 上次解析时文件最后修改时间
     * @param vpkVersion         VPK 格式版本
     * @param fileCount          VPK 内部条目数，解析失败为 -1
     * @param primaryTag         一级标签
     * @param secondaryTags      二级标签
     * @param title              标题
     * @param author             作者
     * @param version            版本
     * @param description        描述
     * @param parseError         解析失败原因，成功为 null
     * @return 元数据值对象
     */
    public static ModMeta fromStored(long parsedSizeBytes, long parsedLastModified, int vpkVersion,
                                     int fileCount, String primaryTag, List<String> secondaryTags,
                                     String title, String author, String version, String description,
                                     String parseError) {
        return new ModMeta(parsedSizeBytes, parsedLastModified, vpkVersion, fileCount, primaryTag,
                secondaryTags, title, author, version, description, parseError);
    }

    /**
     * 判断这份结果是否由「给定的文件状态」派生。
     *
     * @param sizeBytes    当前文件字节数
     * @param lastModified 当前文件最后修改时间
     * @return 指纹完全一致时返回 true
     */
    public boolean matches(long sizeBytes, long lastModified) {
        return parsedSizeBytes == sizeBytes && parsedLastModified == lastModified;
    }

    /**
     * 是否是解析失败的占位结果。
     *
     * @return fileCount 小于 0 时返回 true
     */
    public boolean isParseFailed() {
        return fileCount < 0;
    }

    /**
     * 展示用标题：addoninfo 为空时退回文件名。
     *
     * @param fileName 文件名
     * @return 非空标题
     */
    public String displayTitle(String fileName) {
        return title.isBlank() ? fileName : title;
    }
}
