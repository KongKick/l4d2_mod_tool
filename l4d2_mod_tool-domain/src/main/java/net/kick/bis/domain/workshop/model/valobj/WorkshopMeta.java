package net.kick.bis.domain.workshop.model.valobj;

/*
 * 文件职责：工坊 Mod 的本地 .meta 元数据（与 VPK 同名、同目录），用于离线展示与更新检测。
 * 所属领域：workshop（创意工坊）。
 * 数据来源/去向：下载完成时写入；扫描 Mod 时读取；更新检测后回写 time_updated。
 * 兼容性：字段名沿用原项目 .meta 的 snake_case 契约，已有文件可直接读取。
 */

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 工坊 Mod 元数据。
 *
 * <p>时间字段使用 ISO-8601 / RFC3339 字符串，和原项目 `.meta` 保持一致；
 * `downloadedAt` 是本地下载完成时间，`timeUpdated` 是工坊远端最后更新时间。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class WorkshopMeta {

    /** 工坊物品 ID */
    @JsonProperty("workshop_id")
    private String workshopId;

    /** 工坊标题 */
    @JsonProperty("title")
    private String title;

    /** 作者显示名 */
    @JsonProperty("author")
    private String author;

    /** 工坊描述 */
    @JsonProperty("description")
    private String description;

    /** 预览图地址 */
    @JsonProperty("preview_url")
    private String previewUrl;

    /** 文件下载地址 */
    @JsonProperty("file_url")
    private String fileUrl;

    /** 本地下载完成时间，RFC3339 */
    @JsonProperty("downloaded_at")
    private String downloadedAt;

    /** 工坊远端最后更新时间，RFC3339；未知时为空 */
    @JsonProperty("time_updated")
    private String timeUpdated;
}
