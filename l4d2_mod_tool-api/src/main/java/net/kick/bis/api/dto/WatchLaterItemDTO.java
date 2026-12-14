package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求/响应双向 DTO。
 * 职责：创意工坊「稍后再看」条目；作为 POST /api/v1/workshop/watch-later 的请求体，
 *       同时是 WatchLaterListDTO#items 的响应元素。
 * 使用方：trigger 层 WatchLaterController（新增/列表），数据落 SQLite watch_later 表。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 稍后再看的工坊物品快照。
 *
 * <p>加入时把卡片上可见的信息一并存下来，之后即使工坊接口不可用也能正常展示列表；
 * 重复加入同一物品只刷新快照，不改变加入时间。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WatchLaterItemDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 工坊物品 ID（Steam publishedfileid，纯数字字符串），主键；请求时必填 */
    private String publishedFileId;
    /** 物品标题；请求时为空由服务端回退为「工坊 #ID」 */
    private String title;
    /** 缩略图 URL（http/https），Steam CDN 地址；可空 */
    private String previewUrl;
    /** 作者名（Steam 昵称）；可空 */
    private String creator;
    /** 物品类型（Steam EWorkshopFileType 整型值：0=社区物品，2=收藏集） */
    private int fileType;
    /** 浏览次数，单位：次；可空按 0 处理 */
    private long views;
    /** 订阅数，单位：个；可空按 0 处理 */
    private long subscriptions;
    /** 收藏数，单位：个；可空按 0 处理 */
    private long favorited;
    /** 加入时间（ISO-8601 字符串）；仅响应返回，请求忽略 */
    private String addedAt;
}