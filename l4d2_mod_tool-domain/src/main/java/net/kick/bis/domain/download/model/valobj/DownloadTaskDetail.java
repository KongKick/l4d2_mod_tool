package net.kick.bis.domain.download.model.valobj;

/*
 * 文件职责：下载任务的详情视图（值对象），把任务快照与本地文件 / Mod 元数据 / 工坊信息拼在一起。
 * 所属领域：download（公共下载管理模块）。
 * 关键依赖：DownloadTask（任务快照）。
 * 数据来源：DownloadDetailService 依次查询 mod_meta 缓存、磁盘 VPK 与工坊接口，按可用性逐段补齐。
 * 结构说明：不可变快照，仅作为领域服务返回值，由 trigger 层 Converter 映射为响应 DTO。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 下载任务详情。
 *
 * <p>元数据优先级：mod_meta 缓存 → 磁盘 VPK 现场解析；工坊信息（预览图 / 标签 / 描述）单独查询，
 * 失败只降级、不影响任务本身的信息展示。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DownloadTaskDetail {

    /** 任务快照，必填 */
    private DownloadTask task;

    /** 实际取到的补充信息：meta / vpk / workshop，空列表表示只展示任务本身 */
    @Builder.Default
    private List<String> sources = new ArrayList<>();

    /** 磁盘上的文件是否存在（任务记录存在但文件可能已被删除） */
    private boolean fileExists;

    /** 磁盘文件当前字节数；文件不存在时为 null */
    private Long diskSizeBytes;

    /** 磁盘文件最后修改时间（epoch 毫秒）；文件不存在时为 null */
    private Long diskLastModified;

    /** 是否取到 Mod 元数据（mod_meta 缓存或 VPK 现场解析） */
    private boolean metaAvailable;

    /** addoninfo 中的 Mod 标题 */
    private String modTitle;

    /** 作者 */
    private String author;

    /** 版本 */
    private String version;

    /** 描述 */
    private String description;

    /** 一级标签：地图 / 人物 / 武器 / 其他 */
    private String primaryTag;

    /** 二级标签 */
    @Builder.Default
    private List<String> secondaryTags = new ArrayList<>();

    /** VPK 格式版本（1/2），解析失败为 0 */
    private int vpkVersion;

    /** VPK 内部文件条目数，解析失败为 -1，未解析为 0 */
    private int fileCount;

    /** VPK 解析失败原因；成功或未解析时为 null */
    private String parseError;

    /** 预览图：本地 VPK 提取的 data URL 或工坊封面 URL；没有时为 null */
    private String previewImage;

    /** 工坊图集（完整 http(s) 地址），没有时为空列表 */
    @Builder.Default
    private List<String> previews = new ArrayList<>();

    /** 工坊标签，原样取自工坊页面 */
    @Builder.Default
    private List<String> workshopTags = new ArrayList<>();

    /** 工坊页面链接；没有时为 null */
    private String workshopUrl;
}
