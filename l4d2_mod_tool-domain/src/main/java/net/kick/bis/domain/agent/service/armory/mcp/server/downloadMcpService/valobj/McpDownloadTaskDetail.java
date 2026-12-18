package net.kick.bis.domain.agent.service.armory.mcp.server.downloadMcpService.valobj;

/*
 * 层次：AI Agent 本地工具值对象（l4d2_mod_tool-domain）—— getDownloadTaskDetail 工具返回值。
 * 说明：不返回 previewImage / previews（可能是长 base64 data URL 或大量图片地址），避免撑爆上下文；
 *      描述超过 800 字符截断并标记 descriptionTruncated。
 */

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.util.List;

/**
 * 下载任务详情（AI 工具返回视图）。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class McpDownloadTaskDetail {

    /** 任务摘要 */
    private McpDownloadTask task;

    /** 本地文件当前是否存在 */
    private boolean fileExists;

    /** 磁盘文件字节数；文件不存在时为 null */
    private Long diskSizeBytes;

    /** 磁盘文件最后修改时间，格式 yyyy-MM-dd HH:mm；文件不存在时为 null */
    private String diskLastModified;

    /** 是否读取到 Mod 元数据 */
    private boolean metaAvailable;

    /** Mod 标题 */
    private String modTitle;

    /** Mod 作者 */
    private String author;

    /** Mod 版本 */
    private String version;

    /** Mod 描述（超过 800 字符会截断） */
    private String description;

    /** description 是否被截断 */
    private boolean descriptionTruncated;

    /** 主标签 */
    private String primaryTag;

    /** 次标签列表 */
    private List<String> secondaryTags;

    /** VPK 版本号 */
    private int vpkVersion;

    /** VPK 内文件数量 */
    private int fileCount;

    /** 解析失败原因；解析成功为 null */
    private String parseError;

    /** 工坊标签列表 */
    private List<String> workshopTags;

    /** 工坊创意工坊页面链接；非工坊来源为 null */
    private String workshopUrl;
}