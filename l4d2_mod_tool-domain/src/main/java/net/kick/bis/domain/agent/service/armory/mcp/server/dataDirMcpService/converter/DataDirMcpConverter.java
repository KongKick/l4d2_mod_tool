package net.kick.bis.domain.agent.service.armory.mcp.server.dataDirMcpService.converter;

import net.kick.bis.domain.agent.service.armory.mcp.server.dataDirMcpService.valobj.McpDataDirStatus;
import net.kick.bis.domain.dataDir.model.valobj.DataDirStatus;

/*
 * 文件职责：DataDirStatus → 给 AI 看的 McpDataDirStatus 精简视图。
 * 转换规则：mode 枚举取中文 desc；字节数转 MB 并保留两位小数；空值保持 null（由 @JsonInclude(NON_NULL) 隐藏）。
 */
public final class DataDirMcpConverter {

    private DataDirMcpConverter() {
    }

    /**
     * 把领域状态转换为 AI 工具返回用的精简视图。
     *
     * @param status 领域状态，可为 null
     * @return 精简视图；入参为 null 时返回 null
     */
    public static McpDataDirStatus toMcpDataDirStatus(DataDirStatus status) {
        if (status == null) {
            return null;
        }
        McpDataDirStatus result = new McpDataDirStatus();
        result.setDataDir(status.getDataDir());
        result.setMode(status.getMode() == null ? null : status.getMode().getDesc());
        result.setPortable(Boolean.TRUE.equals(status.getPortable()));
        result.setDefaultDir(status.getDefaultDir());
        result.setPortableDir(status.getPortableDir());
        result.setPortableAvailable(status.getPortableAvailable());
        result.setPendingDir(status.getPendingDir());
        result.setWarning(status.getWarning());
        result.setDatabaseFile(status.getDatabaseFile());
        result.setSnapshotDir(status.getSnapshotDir());
        result.setRecycleDir(status.getRecycleDir());
        result.setLogDir(status.getLogDir());
        result.setDatabaseSizeMb(toMb(status.getDatabaseBytes()));
        result.setSnapshotSizeMb(toMb(status.getSnapshotBytes()));
        result.setRecycleSizeMb(toMb(status.getRecycleBytes()));
        return result;
    }

    /** 字节 → MB，保留两位小数；null 或负数按 0 处理 */
    private static double toMb(Long bytes) {
        if (bytes == null || bytes <= 0) {
            return 0.0;
        }
        return Math.round(bytes / 1048576.0 * 100) / 100.0;
    }
}