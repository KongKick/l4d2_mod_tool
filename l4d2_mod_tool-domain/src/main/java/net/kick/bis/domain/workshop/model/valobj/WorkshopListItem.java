package net.kick.bis.domain.workshop.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 工坊浏览列表卡片领域模型，作为 WorkshopList#items 的元素。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkshopListItem {

    /** 工坊物品 ID（Steam publishedfileid，纯数字字符串），卡片主键 */
    private String publishedFileId;
    /** 物品标题 */
    private String title;
    /** 缩略图 URL（http/https），Steam CDN 地址 */
    private String previewUrl;
    /** 作者名（Steam 昵称） */
    private String creator;
    /** 物品类型（Steam EWorkshopFileType 整型值：0=社区物品，2=收藏集），与 WorkshopItem#fileType 同义，魔法值无枚举 */
    private int fileType;
    /** 浏览次数，单位：次 */
    private long views;
    /** 订阅数，单位：个 */
    private long subscriptions;
    /** 收藏数，单位：个 */
    private long favorited;
    /** 标签列表（英文原文，如 Action、Co-op） */
    private List<String> tags;
}
