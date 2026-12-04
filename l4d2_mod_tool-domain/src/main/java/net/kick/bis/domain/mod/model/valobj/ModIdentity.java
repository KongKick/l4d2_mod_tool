package net.kick.bis.domain.mod.model.valobj;

/*
 * 文件职责：Mod 文件的「机器身份」，用于在文件名被外部修改后仍能认回同一个 VPK。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：无（纯值对象）。
 * 被谁调用：ModManageService 扫描时比对、IModIdentityRepository 持久化。
 * 数据来源：文件系统 fileKey（NTFS 为卷序列号 + 文件索引），不可用时退回大小 + 修改时间。
 * 结构说明：不可变；identityKey 是主键，fileName 只是「当前叫什么」。
 */

import lombok.EqualsAndHashCode;
import lombok.Getter;

import java.util.Locale;

/**
 * Mod 文件身份（值对象）。
 *
 * <p>为什么需要：文件名可能被用户在资源管理器里改名，若以文件名为主键，
 * 改名后标签、隐藏状态、加载顺序都会丢失。文件系统身份（fileKey）在重命名与同卷移动时保持不变，
 * 因此可作为稳定主键。
 *
 * <p>fileKey 缺失时（Windows JDK 恒返回 null、FAT32、部分网络盘）退回
 * 「大小 + 创建时间 + 修改时间」组成的合成键。创建时间在改名与同卷移动时保持不变，
 * 是比修改时间更可靠的兜底依据。
 *
 * <p>生命周期：每次扫描新建。
 * <p>线程安全：不可变，可安全共享。
 */
@Getter
@EqualsAndHashCode
public final class ModIdentity {

    /** 稳定主键：优先文件系统 fileKey，缺失时为 f:size:creationTime:lastModified 合成键 */
    private final String identityKey;

    /** 文件系统 fileKey 原始值；不可用时为 null */
    private final String fileKey;

    /** 当前文件名（保留磁盘原始大小写） */
    private final String fileName;

    /** 当前绝对路径 */
    private final String filePath;

    /** 当前字节数 */
    private final long sizeBytes;

    /** 当前最后修改时间，epoch 毫秒 */
    private final long lastModified;

    /** 创建时间，epoch 毫秒；改名与同卷移动都会保留，用于兜底匹配 */
    private final long creationTime;

    /**
     * @param fileKey      文件系统身份；可为 null
     * @param fileName     当前文件名（不能为空）
     * @param filePath     当前绝对路径
     * @param sizeBytes    字节数
     * @param lastModified 最后修改时间，epoch 毫秒
     * @param creationTime 创建时间，epoch 毫秒
     */
    public ModIdentity(String fileKey, String fileName, String filePath, long sizeBytes, long lastModified,
                       long creationTime) {
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("Mod 文件名不能为空");
        }
        this.fileKey = fileKey == null || fileKey.isBlank() ? null : fileKey;
        this.fileName = fileName;
        this.filePath = filePath;
        this.sizeBytes = sizeBytes;
        this.lastModified = lastModified;
        this.creationTime = creationTime;
        // Windows 上 JDK 的 fileKey 恒为 null，实际主要走合成键；
        // 加入创建时间是因为它在改名/同卷移动时保持不变，比修改时间更难被外部工具改掉
        this.identityKey = this.fileKey == null
                ? "f:" + sizeBytes + ":" + creationTime + ":" + lastModified
                : "k:" + this.fileKey;
    }

    /** 文件名的小写形式，用于与数据库记录比较 */
    public String fileNameKey() {
        return fileName.toLowerCase(Locale.ROOT);
    }

    /** 是否来自文件系统 fileKey（false 表示走的是合成键兜底） */
    public boolean hasFileKey() {
        return fileKey != null;
    }

    /** 内容指纹：大小 + 修改时间，用于 fileKey 缺失时跨设备兜底匹配 */
    public String fingerprint() {
        return sizeBytes + ":" + lastModified;
    }
}
