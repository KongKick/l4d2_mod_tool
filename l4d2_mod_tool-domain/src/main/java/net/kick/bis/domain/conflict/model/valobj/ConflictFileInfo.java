package net.kick.bis.domain.conflict.model.valobj;

/*
 * 文件职责：冲突文件中某个条目在指定 Mod（VPK）里的基础信息（体积、是否外部归档、实际路径）。
 * 所属层：领域层值对象（domain.conflict.model.valobj）。
 * 使用方：ConflictFileService 返回，ConflictFileController 映射为 DTO。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 冲突文件条目基础信息。
 *
 * <p>生命周期：请求级值对象，不可变使用；无持久化。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConflictFileInfo {

    /** VPK 文件名（如 3855633559.vpk） */
    private String vpkName;

    /** VPK 绝对路径 */
    private String vpkPath;

    /** VPK 内实际条目路径（保留原始大小写） */
    private String filePath;

    /** 条目解包后的字节数（含 preload） */
    private long sizeBytes;

    /** 是否位于外部卷（外部卷条目当前不支持直接预览/替换） */
    private boolean external;
}