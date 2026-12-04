package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：数据目录状态，作为 GET /api/v1/dataDir 的 Response.data。
 * 使用方：trigger 层 DataDirController；由 DataDirDtoConverter 从 domain 的 DataDirStatus 映射。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 数据目录状态响应
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DataDirResponseDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 当前生效的数据根目录绝对路径 */
    private String dataDir;

    /** 数据库文件路径 */
    private String databaseFile;

    /** 快照根目录 */
    private String snapshotDir;

    /** 回收站根目录 */
    private String recycleDir;

    /** 日志目录 */
    private String logDir;

    /** 当前模式：default / portable / custom / legacy */
    private String mode;

    /** 是否便携模式：true 时设置页只读 */
    private Boolean portable;

    /** 系统默认目录 */
    private String defaultDir;

    /** 程序目录下的便携目录候选 */
    private String portableDir;

    /** 便携目录是否可用（存在且可写） */
    private Boolean portableAvailable;

    /** 待生效的切换请求目标目录；没有时为 null */
    private String pendingDir;

    /** 启动时的迁移失败等警告；正常时为 null */
    private String warning;

    /** 数据库文件占用字节数 */
    private Long databaseBytes;

    /** 快照目录占用字节数 */
    private Long snapshotBytes;

    /** 回收站目录占用字节数 */
    private Long recycleBytes;
}
