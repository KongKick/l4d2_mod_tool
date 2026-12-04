package net.kick.bis.domain.dataDir.model.valobj;

import lombok.Builder;
import lombok.Data;
import net.kick.bis.types.enums.DataDirModeEnum;

/**
 * 数据目录状态：设置页展示与切换请求的返回值。
 *
 * <p>路径均为绝对路径；尺寸以字节为单位。
 */
@Data
@Builder
public class DataDirStatus {

    /** 当前生效的数据根目录 */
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
    private DataDirModeEnum mode;

    /** 是否便携模式（数据跟随程序目录，设置页只读） */
    private Boolean portable;

    /** 系统默认目录，用于「恢复默认」展示 */
    private String defaultDir;

    /** 程序目录下的便携目录候选 */
    private String portableDir;

    /** 便携目录是否可用（存在且可写） */
    private Boolean portableAvailable;

    /** 待生效的切换请求目标目录，没有时为 null */
    private String pendingDir;

    /** 启动时的迁移失败等警告，正常时为 null */
    private String warning;

    /** 数据库文件占用字节数，未知为 0 */
    private Long databaseBytes;

    /** 快照目录占用字节数，未知为 0 */
    private Long snapshotBytes;

    /** 回收站目录占用字节数，未知为 0 */
    private Long recycleBytes;
}
