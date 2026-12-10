package net.kick.bis.domain.mod.model.entity;

/*
 * 文件职责：Mod 领域实体，以文件名标识一个 VPK，持有它的当前位置、启停状态、文件属性与解析元数据。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：ModMeta（解析结果值对象）、ModLocationEnum（位置枚举）。
 * 被谁调用：ModManageService 扫描与启停、ModDetailService 组装详情、ProblemScanService / ModelStatsService 读取。
 * 数据来源：addons 目录磁盘扫描 + mod_meta 表缓存。
 * 结构说明：可变实体，但状态只能通过 attachMeta / attachWorkshopMeta / relocate 语义方法变更；
 *           解析元数据为 null 表示尚未解析，调用方必须通过 accessor 或 isMetaReusable 判断。
 */

import lombok.EqualsAndHashCode;
import lombok.Getter;
import net.kick.bis.domain.mod.model.valobj.ModIdentity;
import net.kick.bis.domain.mod.model.valobj.ModMeta;
import net.kick.bis.domain.workshop.model.valobj.WorkshopMeta;
import net.kick.bis.types.enums.ModLocationEnum;
import org.apache.commons.lang3.StringUtils;

import java.util.List;
import java.util.Locale;

/**
 * Mod 实体：一个 VPK 文件在 addons 中的身份与当前状态
 *
 * <p>为什么是实体而不是值对象：它的身份是文件名，身份在状态变化中保持不变——
 * 启用/禁用只是把文件在 root 与 disabled 之间移动（路径、位置、启停状态都变了），
 * 重新解析后标题、标签也会变，但「这个 Mod」依然是同一个。
 * 值对象则要求不可变且按属性相等，两者语义完全不同，因此这里的 equals 只比较文件名。
 *
 * <p>职责边界：表达「这个 Mod 现在是什么状态」以及状态的合法变更规则；
 * 不做磁盘操作（在 ModManageService），不做 VPK 解析（VpkParser）。
 *
 * <p>生命周期：每次目录扫描新建；toggle 后重新生成。非 Spring Bean。
 * <p>线程安全：否（可变实体），实例不在线程间共享。
 * <p>可变状态：filePath / location / fileSize / lastModified / meta；fileName 是身份，创建后不变。
 */
@Getter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public final class ModEntity {

    /** 身份：VPK 文件名（含扩展名，保留磁盘原始大小写） */
    @EqualsAndHashCode.Include
    private final String fileName;

    /** 身份的小写形式，作为缓存键与判重键 */
    private final String cacheKey;

    /** 文件当前绝对路径 */
    private String filePath;

    /** 所在位置：ROOT = addons 根目录，DISABLED = addons/disabled，WORKSHOP = addons/workshop */
    private ModLocationEnum location;

    /** 当前文件字节数；读取失败为 0 */
    private long fileSize;

    /** 当前文件最后修改时间（epoch 毫秒）；读取失败为 0 */
    private long lastModified;

    /** 文件创建时间（epoch 毫秒）；改名与同卷移动保持不变，用作身份兜底；读取失败为 0 */
    private long creationTime;

    /** 解析结果；null 表示尚未解析 */
    private ModMeta meta;

    /** 工坊 .meta 元数据；null 表示没有或工坊信息存储关闭 */
    private WorkshopMeta workshopMeta;

    /** 是否允许 .meta 覆盖标题/作者/描述；信息存储关闭时只读取工坊 ID */
    private boolean workshopMetaDisplayEnabled;

    /** 是否存在工坊新版本；仅在更新检测开启且远端更新时间晚于本地下载时间时为 true */
    private boolean workshopHasUpdate;

    /** 文件系统身份；null 表示尚未探测（老对象或探测失败） */
    private String fileKey;

    /**
     * 创建实体。
     *
     * @param fileName 文件名（含扩展名），作为身份，不能为空
     * @param filePath 文件绝对路径
     * @param location 所在位置
     * @throws IllegalArgumentException 文件名为空或位置为空时
     */
    public ModEntity(String fileName, String filePath, ModLocationEnum location) {
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("Mod 文件名不能为空");
        }
        if (location == null) {
            throw new IllegalArgumentException("Mod 位置不能为空：" + fileName);
        }
        this.fileName = fileName;
        this.cacheKey = fileName.toLowerCase(Locale.ROOT);
        this.filePath = filePath;
        this.location = location;
    }

    /**
     * 是否处于启用状态。
     *
     * <p>disabled 视为禁用；root 与 workshop 都视为启用（工坊文件由游戏加载，但不能直接启停）。
     *
     * @return 启用返回 true
     */
    public boolean isEnabled() {
        return location != ModLocationEnum.DISABLED;
    }

    /**
     * 是否可以被直接启停：工坊文件必须先转移，不能直接切换。
     *
     * @return 可切换返回 true
     */
    public boolean isToggleable() {
        return location != ModLocationEnum.WORKSHOP;
    }

    /**
     * 记录当前磁盘文件属性（扫描或移动后调用），作为解析缓存的指纹。
     *
     * @param fileSize     文件字节数
     * @param lastModified 最后修改时间，epoch 毫秒
     */
    public void updateFileStats(long fileSize, long lastModified) {
        this.fileSize = fileSize;
        this.lastModified = lastModified;
    }

    /**
     * 记录文件创建时间（扫描时与文件属性一起读取）。
     *
     * @param creationTime 创建时间，epoch 毫秒；读取失败传 0
     */
    public void updateCreationTime(long creationTime) {
        this.creationTime = creationTime;
    }

    /**
     * 记录文件系统身份（fileKey）。重命名与同卷移动不会改变它，用于识别外部改名。
     *
     * @param fileKey 文件系统 fileKey；不支持时传 null
     */
    public void updateFileKey(String fileKey) {
        this.fileKey = fileKey;
    }

    /**
     * 生成当前状态的文件身份快照。
     *
     * @return 文件身份值对象
     */
    public ModIdentity toIdentity() {
        return new ModIdentity(fileKey, fileName, filePath, fileSize, lastModified, creationTime);
    }

    /**
     * 挂载解析元数据（整体替换，不逐字段修改）。
     *
     * @param meta 解析结果；为 null 时忽略，保持原值
     */
    public void attachMeta(ModMeta meta) {
        if (meta != null) {
            this.meta = meta;
        }
    }

    /**
     * 挂载工坊 .meta 与更新状态。
     *
     * @param meta       工坊元数据；null 时忽略
     * @param hasUpdate  远端是否比本地下载版本更新
     */
    public void attachWorkshopMeta(WorkshopMeta meta, boolean hasUpdate) {
        if (meta != null) {
            this.workshopMeta = meta;
            this.workshopMetaDisplayEnabled = true;
            this.workshopHasUpdate = hasUpdate;
        }
    }

    /**
     * 只挂载工坊身份（ID），不覆盖 VPK 的标题/作者/描述，也不计算更新标记。
     *
     * @param meta 工坊元数据；null 时忽略
     */
    public void attachWorkshopIdentity(WorkshopMeta meta) {
        if (meta != null) {
            this.workshopMeta = meta;
            this.workshopMetaDisplayEnabled = false;
            this.workshopHasUpdate = false;
        }
    }

    /**
     * 更新文件位置（启停移动后调用）。
     *
     * @param filePath 新的绝对路径
     * @param location 新的位置
     */
    public void relocate(String filePath, ModLocationEnum location) {        if (location == null) {
            throw new IllegalArgumentException("Mod 位置不能为空：" + fileName);
        }
        this.filePath = filePath;
        this.location = location;
    }

    /**
     * 判断给定元数据是否可直接复用于当前文件状态。
     *
     * @param candidate 候选中缓存的元数据
     * @return 元数据非空、未标记解析失败、且指纹与当前文件一致时返回 true
     */
    public boolean isMetaReusable(ModMeta candidate) {
        return candidate != null
                && !candidate.isParseFailed()
                && candidate.matches(fileSize, lastModified);
    }

    /** 是否已有可用的解析元数据 */
    public boolean hasMeta() {
        return meta != null;
    }

    /** VPK 格式版本；未解析为 0 */
    public int getVpkVersion() {
        return meta == null ? 0 : meta.getVpkVersion();
    }

    /**
     * VPK 内部条目数。
     *
     * <p>未解析与解析失败都返回 -1，调用方需要区分时用 {@link #getParseError()}。
     */
    public int getFileCount() {
        return meta == null ? -1 : meta.getFileCount();
    }

    /** 一级标签；未解析为空串 */
    public String getPrimaryTag() {
        return meta == null ? "" : meta.getPrimaryTag();
    }

    /** 二级标签只读副本；未解析为空列表 */
    public List<String> getSecondaryTags() {
        return meta == null ? List.of() : meta.getSecondaryTags();
    }

    /** addoninfo 标题；工坊 .meta 有标题时优先，未解析为空串 */
    public String getTitle() {
        if (workshopMetaDisplayEnabled && workshopMeta != null && StringUtils.isNotBlank(workshopMeta.getTitle())) {
            return workshopMeta.getTitle();
        }
        return meta == null ? "" : meta.getTitle();
    }

    /** 作者；工坊 .meta 有作者时优先，未解析为空串 */
    public String getAuthor() {
        if (workshopMetaDisplayEnabled && workshopMeta != null && StringUtils.isNotBlank(workshopMeta.getAuthor())) {
            return workshopMeta.getAuthor();
        }
        return meta == null ? "" : meta.getAuthor();
    }

    /** 版本；未解析为空串 */
    public String getVersion() {
        return meta == null ? "" : meta.getVersion();
    }

    /** 描述；工坊 .meta 有描述时优先，未解析为空串 */
    public String getDescription() {
        if (workshopMetaDisplayEnabled && workshopMeta != null
                && StringUtils.isNotBlank(workshopMeta.getDescription())) {
            return workshopMeta.getDescription();
        }
        return meta == null ? "" : meta.getDescription();
    }

    /** 工坊 ID；没有 .meta 时为 null */
    public String getWorkshopId() {
        return workshopMeta == null ? null : workshopMeta.getWorkshopId();
    }

    /** 是否有工坊新版本 */
    public boolean isWorkshopHasUpdate() {
        return workshopHasUpdate;
    }

    /** 工坊远端最后更新时间，RFC3339；未知时为 null */
    public String getWorkshopTimeUpdated() {
        return workshopMeta == null ? null : workshopMeta.getTimeUpdated();
    }

    /** 解析失败原因；成功或未解析为 null */
    public String getParseError() {
        return meta == null ? null : meta.getParseError();
    }

    /** 展示用标题：addoninfo 为空时退回文件名 */
    public String getDisplayTitle() {
        return meta == null ? fileName : meta.displayTitle(fileName);
    }

    /** 缓存键（小写文件名） */
    public String getCacheKey() {
        return cacheKey;
    }

    /** 兼容旧字段名：描述（前端 DTO 字段为 desc） */
    public String getDesc() {
        return getDescription();
    }
}
