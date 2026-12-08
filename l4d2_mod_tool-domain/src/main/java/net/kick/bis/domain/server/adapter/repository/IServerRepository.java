package net.kick.bis.domain.server.adapter.repository;

import net.kick.bis.domain.server.model.valobj.RecentServer;
import net.kick.bis.domain.server.model.valobj.SavedServer;
import net.kick.bis.types.enums.ServerSortEnum;

import java.util.List;

/**
 * 服务器仓储端口：读写 server / recent_server 两张表。
 *
 * <p>由 infrastructure 层用 SQLite + MyBatis-Plus 实现；领域层只依赖本接口。
 */
public interface IServerRepository {

    /**
     * 查询全部收藏服务器。
     *
     * @return 按 weight 降序的列表，无数据时返回空列表
     * 副作用：只读 server 表
     */
    List<SavedServer> findServers();

    /**
     * 按指定字段与方向查询收藏服务器。
     *
     * @param sort      排序字段：名称 / 创建时间 / 更新时间；null 按 weight 降序
     * @param ascending true 正序 / false 倒序
     * @return 排序后的列表，无数据时返回空列表
     * 副作用：只读 server 表
     */
    List<SavedServer> findServers(ServerSortEnum sort, boolean ascending);

    /**
     * 按 ID 查询单条收藏。
     *
     * @param id 记录 ID
     * @return 对应记录，不存在时返回 null
     * 副作用：只读 server 表
     */
    SavedServer findServer(String id);

    /**
     * 写入/覆盖一条收藏（不存在则插入，存在则更新）。
     *
     * @param server 收藏记录，id 必填
     * 副作用：写入 server 表的一行
     */
    void upsertServer(SavedServer server);

    /**
     * 删除收藏。
     *
     * @param id 记录 ID；不存在时静默成功
     * 副作用：删除 server 表的一行
     */
    void deleteServer(String id);

    /**
     * 查询最近连接记录。
     *
     * @param limit 最多返回条数
     * @return 按 lastConnectedAt 降序的列表，无数据时返回空列表
     * 副作用：只读 recent_server 表
     */
    List<RecentServer> findRecent(int limit);

    /**
     * 写入/覆盖一条最近连接记录（以地址为键，大小写不敏感）。
     *
     * @param recent 最近连接记录，address 必填
     * 副作用：写入 recent_server 表的一行
     */
    void upsertRecent(RecentServer recent);

    /**
     * 按地址删除最近连接记录（大小写不敏感）。
     *
     * @param address 规范化后的服务器地址
     * 副作用：删除 recent_server 表的一行
     */
    void deleteRecent(String address);

    /**
     * 判断服务器数据是否为空，供 JSON 一次性迁移判断是否需要导入。
     *
     * @return true 表示 server 与 recent_server 两张表都没有数据
     * 副作用：只读两张表
     */
    boolean isEmpty();
}
