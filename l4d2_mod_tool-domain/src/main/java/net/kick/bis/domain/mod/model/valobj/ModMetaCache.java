package net.kick.bis.domain.mod.model.valobj;

/*
 * 文件职责：mod_meta 表的一行在领域层的读模型，把「身份 + 上次记录的路径 + 解析结果」组合成一个值。
 * 所属领域：mod（Mod 管理）。
 * 关键依赖：ModMeta（解析结果值对象）。
 * 被谁调用：IModMetaRepository 返回给 ModManageService。
 * 数据来源：SQLite mod_meta 表。
 * 结构说明：不可变值对象；之所以不把路径塞进 ModMeta，是为了保持 ModMeta 与文件身份无关。
 */

import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * Mod 元数据缓存条目（值对象）
 *
 * <p>为什么单独定义：{@link ModMeta} 是「解析结果」，与文件名无关；
 * 缓存行需要额外携带「这行属于哪个文件、上次记录在哪个路径」，二者职责不同，不能混在一个值对象里。
 *
 * <p>生命周期：每次查询缓存时新建，只用于比对，不进入实体。
 * <p>线程安全：不可变，可安全共享。
 */
@Getter
@EqualsAndHashCode
public final class ModMetaCache {

    /** 缓存键：文件名（小写） */
    private final String cacheKey;

    /** 上次记录的文件绝对路径（可能因启停移动而过期） */
    private final String filePath;

    /** 解析结果 */
    private final ModMeta meta;

    /** 上次记录的禁用状态（true 表示位于 disabled 目录） */
    private final boolean disabled;

    /**
     * @param cacheKey 文件名（小写）
     * @param filePath 上次记录的文件绝对路径，可为 null
     * @param meta     解析结果，不能为 null
     * @param disabled 上次记录的禁用状态
     */
    public ModMetaCache(String cacheKey, String filePath, ModMeta meta, boolean disabled) {
        if (cacheKey == null || cacheKey.isBlank()) {
            throw new IllegalArgumentException("缓存键不能为空");
        }
        if (meta == null) {
            throw new IllegalArgumentException("缓存元数据不能为空：" + cacheKey);
        }
        this.cacheKey = cacheKey;
        this.filePath = filePath;
        this.meta = meta;
        this.disabled = disabled;
    }
}
