package net.kick.bis.domain.server.model.valobj;

/*
 * 文件职责：服务器配置导出包中的单条记录（值对象），只保留可移植的 name / address。
 * 所属领域：server。
 * 关键依赖：无。
 * 数据来源/去向：由 ServerConfigExport 承载；导入时按 address 去重后写入 server 表。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 可移植的服务器配置条目。
 *
 * <p>不含本地 id 与 weight：id 是库内主键，weight 是本地排序，导入端重新分配，避免跨机器冲突。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ServerConfigEntry {

    /** 显示名称，可空；导入时为空则回退为规范化地址 */
    private String name;
    /** 服务器地址，必填；导入时统一走 normalizeAddress 规范化 */
    private String address;
}
