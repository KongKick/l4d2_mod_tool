package net.kick.bis.domain.cfgStore.adapter.repository;

/**
 * 应用配置仓储端口：以键值对形式读写 app_config 表。
 *
 * <p>由 infrastructure 层用 SQLite + MyBatis-Plus 实现；领域层只依赖本接口。
 */
public interface IAppConfigRepository {

    /**
     * 读取单个配置项。
     *
     * @param key 配置键
     * @return 配置值；键不存在或值为空时返回 null
     * 副作用：只读 app_config 表
     */
    String find(String key);

    /**
     * 写入/覆盖单个配置项（不存在则插入，存在则更新）。
     *
     * @param key   配置键
     * @param value 配置值，null 按空串存储（避免 MyBatis-Plus 默认忽略 null 字段导致无法清空）
     * 副作用：写入 app_config 表的一行
     */
    void upsert(String key, String value);

    /**
     * 判断配置表是否为空，供 JSON 一次性迁移判断是否需要导入。
     *
     * @return true 表示表中没有任何配置行
     * 副作用：只读 app_config 表
     */
    boolean isEmpty();
}
