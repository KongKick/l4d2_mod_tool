package net.kick.bis.domain.server.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 收藏的服务器。
 *
 * <p>对应 SQLite 的 server 表（字段转换由 infrastructure 的 repository 完成）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SavedServer {

    /** 记录 ID，可空：保存时为空表示新增（服务端生成），非空表示更新；删除时必填 */
    private String id;
    /** 显示名称，可空；服务端会去除首尾空白 */
    private String name;
    /** 规范化后的地址 host:port */
    private String address;
    /** 排序权重，越大越靠前 */
    private Integer weight;
    /** 创建时间（ISO-8601 字符串）；新增记录由数据库自动填充 */
    private String createdAt;
    /** 最后更新时间（ISO-8601 字符串） */
    private String updatedAt;
}
