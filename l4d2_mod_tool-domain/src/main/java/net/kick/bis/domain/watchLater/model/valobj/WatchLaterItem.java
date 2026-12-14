package net.kick.bis.domain.watchLater.model.valobj;

/*
 * 文件职责：稍后再看的工坊物品快照领域模型。
 * 所属层：domain / 领域层，只描述「想稍后处理的工坊物品」，不关心存储形态。
 * 关键依赖：无（纯 POJO），由 IWatchLaterRepository 持久化、WatchLaterService 维护语义。
 * 数据流：trigger 层请求 → WatchLaterService → 本对象 → repository → SQLite watch_later 表。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 稍后再看的工坊物品。
 *
 * <p>字段是加入时的快照：工坊接口失效或物品被下架时，列表仍能展示标题、封面与统计；
 * 打开详情时仍以工坊实时接口为准，本对象只负责列表展示与回到详情页。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WatchLaterItem {

    /** 工坊物品 ID（Steam publishedfileid，纯数字字符串），主键 */
    private String publishedFileId;
    /** 物品标题 */
    private String title;
    /** 缩略图 URL（http/https），Steam CDN 地址 */
    private String previewUrl;
    /** 作者名（Steam 昵称） */
    private String creator;
    /** 物品类型（Steam EWorkshopFileType 整型值：0=社区物品，2=收藏集） */
    private int fileType;
    /** 浏览次数，单位：次 */
    private long views;
    /** 订阅数，单位：个 */
    private long subscriptions;
    /** 收藏数，单位：个 */
    private long favorited;
    /** 加入时间（ISO-8601 字符串）；重复加入不改变该值 */
    private String addedAt;
}