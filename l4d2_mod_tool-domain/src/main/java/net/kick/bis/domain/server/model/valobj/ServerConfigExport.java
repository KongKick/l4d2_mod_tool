package net.kick.bis.domain.server.model.valobj;

/*
 * 文件职责：服务器配置导出包（值对象），是「复制配置 / 导出文件」的磁盘契约。
 * 所属领域：server。
 * 关键依赖：ServerConfigEntry。
 * 数据来源/去向：由 ServerRegistryService#exportConfig 从 server 表组装，经 ObjectMapper 写 JSON 文件；
 *                导入时同一结构由 #importConfigText 解析。字段名即文件契约，改名视为不兼容变更。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 服务器配置导出包。
 *
 * <p>JSON 形态：{"version":1,"exportedAt":"2026-12-02 10:00:00","servers":[{"name":"...","address":"..."}]}。
 * 导入端同时兼容只含 <code>servers</code> 数组的对象与裸数组，便于用户手改文件。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ServerConfigExport {

    /** 导出格式版本，当前固定 1 */
    @Builder.Default
    private Integer version = 1;

    /** 导出时间（本地时间 yyyy-MM-dd HH:mm:ss），仅作人读信息，导入时不校验 */
    private String exportedAt;

    /** 收藏服务器列表；不带本地 id 与 weight，导入时由服务端重新分配 */
    @Builder.Default
    private List<ServerConfigEntry> servers = new ArrayList<>();
}
