package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：下载任务详情，作为 GET /api/v1/downloads/detail 的 Response.data。
 * 使用方：trigger 层 DownloadController#detail，由 DownloadDtoConverter 从 domain 的 DownloadTaskDetail 映射。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 下载任务详情响应
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DownloadTaskDetailDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 任务快照：来源、状态、进度、时间等列表字段 */
    private DownloadTaskDTO task;

    /** 本次实际取到的补充信息来源：mod_meta / vpk / workshop */
    @Builder.Default
    private List<String> sources = new ArrayList<>();

    /** 磁盘文件是否存在（任务记录存在但文件可能已删除） */
    private boolean fileExists;

    /** 磁盘文件当前字节数；文件不存在时为 null */
    private Long diskSizeBytes;

    /** 磁盘文件最后修改时间（epoch 毫秒）；文件不存在时为 null */
    private Long diskLastModified;

    /** 是否取到 Mod 元数据 */
    private boolean metaAvailable;

    /** addoninfo 中的 Mod 标题 */
    private String modTitle;

    /** 作者 */
    private String author;

    /** 版本 */
    private String version;

    /** 描述 */
    private String description;

    /** 一级标签 */
    private String primaryTag;

    /** 二级标签 */
    @Builder.Default
    private List<String> secondaryTags = new ArrayList<>();

    /** VPK 格式版本（1/2），解析失败为 0 */
    private int vpkVersion;

    /** VPK 内部文件条目数，解析失败为 -1 */
    private int fileCount;

    /** VPK 解析失败原因；成功或未解析时为 null */
    private String parseError;

    /** 预览图：本地 VPK 的 data URL 或工坊封面 URL；没有时为 null */
    private String previewImage;

    /** 工坊图集（完整 http(s) 地址） */
    @Builder.Default
    private List<String> previews = new ArrayList<>();

    /** 工坊标签 */
    @Builder.Default
    private List<String> workshopTags = new ArrayList<>();

    /** 工坊页面链接；没有时为 null */
    private String workshopUrl;
}
