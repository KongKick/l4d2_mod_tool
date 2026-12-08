package net.kick.bis.domain.server.service;

import net.kick.bis.domain.server.model.valobj.RecentServer;
import net.kick.bis.domain.server.model.valobj.SavedServer;
import net.kick.bis.domain.server.model.valobj.ServerImportResult;
import net.kick.bis.domain.server.model.valobj.ServerStatus;
import net.kick.bis.domain.server.model.valobj.ServerStorage;
import net.kick.bis.types.enums.ServerSortEnum;

import java.util.List;

/**
 * 服务器收藏与直连领域服务：收藏/最近连接的持久化读写、直连调起 Steam、A2S_INFO 状态查询。
 */
public interface IServerRegistryService {

    /**
     * 读取收藏（按 weight 降序）与最近连接列表。
     *
     * @return 存储快照（每次从库新建对象，调用方修改不影响库）
     * 副作用：只读 server / recent_server 表
     */
    ServerStorage get();

    /**
     * 读取收藏（按指定字段与方向排序）与最近连接列表。
     *
     * @param sort      排序字段：名称 / 创建时间 / 更新时间；null 按 weight 降序
     * @param ascending true 正序 / false 倒序；时间缺失的记录固定排最后
     * @return 存储快照（每次从库新建对象，调用方修改不影响库）
     * 副作用：只读 server / recent_server 表
     */
    ServerStorage get(ServerSortEnum sort, boolean ascending);

    /**
     * 新增或更新收藏。
     *
     * @param request 请求模型；id 命中已有记录则更新，否则新建 UUID；address 必填并会规范化
     * @return 保存后的记录
     * @throws IllegalArgumentException 参数为空或地址非法
     * @throws IllegalStateException 数据库写入失败
     * 副作用：写入 server 表的一行
     */
    SavedServer save(SavedServer request);

    /**
     * 删除收藏。
     *
     * @param id 记录 ID；不存在时静默成功
     * @throws IllegalStateException 数据库写入失败
     * 副作用：删除 server 表的一行
     */
    void delete(String id);

    /**
     * 直接连接：写入最近记录（最多保留 10 条），再用 Steam 协议打开服务器。
     *
     * @param name    显示名，空则用规范化地址
     * @param address 服务器地址，可为 steam://connect/ 形式或省略端口
     * @return 最新一条最近连接记录
     * @throws IllegalArgumentException 地址非法
     * @throws IllegalStateException 数据库写入失败或调起 Steam 失败
     * 副作用：写入 recent_server 表并裁剪超出 10 条的旧记录；启动外部进程打开 steam://connect/&lt;address&gt;
     */
    RecentServer join(String name, String address);

    /**
     * 发起 A2S_INFO 查询并统计耗时。
     *
     * @param address 服务器地址（会先规范化）
     * @return 在线时含 name/map/players/maxPlayers/pingMs；离线时 online=false 且带 error
     * @throws IllegalArgumentException 地址非法（规范化阶段抛出，不会被吞掉）
     * 副作用：UDP 网络请求（1.5 秒超时，challenge 时重发一次）；不修改任何持久化状态
     */
    ServerStatus status(String address);

    /**
     * 导出收藏配置为 JSON 文本，用于「复制配置」写入剪贴板。
     *
     * @param ids 只导出这些收藏 id；null 或空表示导出全部收藏
     * @return 含 version / exportedAt / servers 的 JSON 字符串；无匹配收藏时 servers 为空数组
     * 副作用：只读 server 表
     */
    String exportConfig(List<String> ids);

    /**
     * 把全部收藏导出为 JSON 文本（等价于 {@link #exportConfig(List)} 传 null）。
     *
     * @return 含 version / exportedAt / servers 的 JSON 字符串；无收藏时 servers 为空数组
     * 副作用：只读 server 表
     */
    String exportConfig();

    /**
     * 把 JSON 文本解析并批量导入收藏（按地址去重）。
     *
     * @param json 配置 JSON；支持导出包对象、只含 servers 数组的对象、以及裸数组
     * @return 新增 / 更新 / 跳过 / 失败 的统计与失败原因
     * @throws IllegalArgumentException 文本为空或不是合法 JSON / 不是数组结构
     * 副作用：写入 server 表（同地址已存在则覆盖名称，保留原 id 与 weight）
     */
    ServerImportResult importConfigText(String json);

    /**
     * 读取本地 JSON 配置文件并批量导入收藏。
     *
     * @param path 本地文件绝对路径
     * @return 与 {@link #importConfigText(String)} 相同
     * @throws IllegalArgumentException 路径为空或不是 .json 文件
     * @throws IllegalStateException    文件不存在或读取失败
     * 副作用：写 server 表；不移动、不删除源文件
     */
    ServerImportResult importConfigFile(String path);

    /**
     * 把收藏导出为 JSON 文件。
     *
     * @param path 目标文件绝对路径（目录需已存在）
     * @param ids  只导出这些收藏 id；null 或空表示导出全部收藏
     * @return 写入的文件绝对路径
     * @throws IllegalArgumentException 路径为空或不是 .json 文件
     * @throws IllegalStateException    写入失败
     * 副作用：覆盖写入目标文件
     */
    String exportConfigFile(String path, List<String> ids);
}
