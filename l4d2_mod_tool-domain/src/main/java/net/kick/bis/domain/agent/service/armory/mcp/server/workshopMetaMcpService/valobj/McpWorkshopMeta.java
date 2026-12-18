package net.kick.bis.domain.agent.service.armory.mcp.server.workshopMetaMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：某个 VPK 对应工坊 .meta 伴随文件的只读诊断视图（含开关状态与更新可用性判断）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 工坊 .meta 只读诊断结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpWorkshopMeta {

    /** 查询的 VPK 绝对路径（原样返回） */
    private String vpkPath;
    /** 是否存在且可解析的 .meta（false 表示文件不存在、JSON 损坏或工坊 ID 为空） */
    private boolean metaPresent;
    /** 工坊信息存储开关当前是否开启 */
    private boolean metaEnabled;
    /** Mod 更新检测开关当前是否开启（需同时开启信息存储） */
    private boolean updateCheckEnabled;
    /** 远端更新时间是否晚于本地下载时间（仅当 metaPresent=true 时可能为 true；不代表自动检测已开启） */
    private boolean updateAvailable;
    /** 工坊物品 ID */
    private String workshopId;
    /** 工坊标题 */
    private String title;
    /** 作者显示名 */
    private String author;
    /** 工坊描述（过长会截断） */
    private String description;
    /** 描述是否被截断 */
    private boolean descriptionTruncated;
    /** 预览图地址 */
    private String previewUrl;
    /** 文件下载地址 */
    private String fileUrl;
    /** 本地下载完成时间（RFC3339 字符串） */
    private String downloadedAt;
    /** 工坊远端最后更新时间（RFC3339 字符串）；未知时为空 */
    private String timeUpdated;
}