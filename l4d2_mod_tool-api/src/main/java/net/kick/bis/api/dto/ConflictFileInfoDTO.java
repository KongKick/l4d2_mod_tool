package net.kick.bis.api.dto;

/*
 * 文件职责：冲突文件在指定 Mod（VPK）中的条目基础信息响应。
 * 所属层：api 层 DTO；由 ConflictFileController 返回。
 */

import lombok.Data;

/**
 * 冲突文件条目基础信息。
 */
@Data
public class ConflictFileInfoDTO {

    /** VPK 文件名 */
    private String vpkName;

    /** VPK 绝对路径 */
    private String vpkPath;

    /** VPK 内实际条目路径 */
    private String filePath;

    /** 条目字节数 */
    private long sizeBytes;

    /** 是否位于外部卷 */
    private boolean external;
}