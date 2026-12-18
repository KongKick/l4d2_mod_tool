package net.kick.bis.domain.agent.service.armory.mcp.server.dataDirMcpService.valobj;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/*
 * 文件职责：给 AI 工具返回用的数据目录状态精简视图。
 * 与 DataDirStatus 的差异：mode 转为中文描述、字节数转为 MB 数值（两位小数），其余为设置页会展示的用户可见信息。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpDataDirStatus {

    /** 当前生效的数据根目录（绝对路径） */
    private String dataDir;

    /** 当前模式中文描述：默认位置 / 便携模式 / 自定义目录 / 旧版目录 */
    private String mode;

    /** 是否便携模式：数据跟随程序目录，此时不能修改数据目录 */
    private boolean portable;

    /** 系统默认数据目录（绝对路径），用于「恢复默认」 */
    private String defaultDir;

    /** 程序目录下的便携目录候选路径 */
    private String portableDir;

    /** 便携目录是否可用（存在且可写） */
    private Boolean portableAvailable;

    /** 已登记、待下次启动生效的切换目标目录；没有时为 null */
    private String pendingDir;

    /** 启动时的迁移失败等警告；正常时为 null */
    private String warning;

    /** 数据库文件路径 */
    private String databaseFile;

    /** 快照目录路径 */
    private String snapshotDir;

    /** 回收站目录路径 */
    private String recycleDir;

    /** 日志目录路径 */
    private String logDir;

    /** 数据库文件占用大小（MB，两位小数） */
    private double databaseSizeMb;

    /** 快照目录占用大小（MB，两位小数） */
    private double snapshotSizeMb;

    /** 回收站目录占用大小（MB，两位小数） */
    private double recycleSizeMb;
}