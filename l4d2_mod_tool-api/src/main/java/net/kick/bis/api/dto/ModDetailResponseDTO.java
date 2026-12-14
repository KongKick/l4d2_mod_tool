package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：单个 Mod 的详情，作为 GET /api/v1/mods/detail 的 Response.data。
 * 使用方：trigger 层 ModController#detail，由 ModDtoConverter 从 domain 的 ModDetail 映射。
 * 说明：列表字段与 ModInfoResponseDTO 保持一致，额外返回预览图与地图战役/章节；
 *       小图直接给 base64 data URL，超大图或 native image 无法转码时给 previewUrl，
 *       前端按需从 /api/v1/mods/preview 流式加载，避免详情 JSON 膨胀。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * Mod 详情响应
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ModDetailResponseDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 文件名，如 xxx.vpk */
    private String fileName;

    /** 绝对路径 */
    private String filePath;

    /** 文件字节数 */
    private Long sizeBytes;

    /** 是否启用 */
    private Boolean enabled;

    /** 是否禁用：true 表示文件位于 addons/disabled，游戏不加载；与 enabled 互为反值 */
    private Boolean disabled;

    /** 所在位置：root / disabled / workshop */
    private String location;

    /** 最后修改时间（epoch 毫秒） */
    private Long lastModified;

    /** VPK 格式版本（1/2），解析失败为 0 */
    private Integer vpkVersion;

    /** VPK 内部文件条目数，解析失败为 -1 */
    private Integer fileCount;

    /** 一级标签：地图/人物/武器/其他 */
    private String primaryTag;

    /** 二级标签：角色名、武器类型、战役名等 */
    private List<String> secondaryTags;

    /** 是否隐藏：true 时默认不在列表展示，不影响游戏加载 */
    private Boolean hidden;

    /** addoninfo.txt 中的 Mod 名称 */
    private String title;

    /** 作者 */
    private String author;

    /** 版本 */
    private String version;

    /** 描述 */
    private String desc;

    /** 预览图 data URL（image/jpeg、image/png、image/gif）；无可用图片时为 null */
    private String previewImage;

    /**
     * 预览图流式接口（相对路径，如 /api/v1/mods/preview?fileName=xxx.vpk）。
     *
     * <p>仅在存在预览图时返回。native image 无法用 AWT/ImageIO 缩放超大图时，
     * previewImage 为 null，前端改用该地址加载原图，避免详情接口返回几十 MB 的 base64。
     */
    private String previewUrl;

    /** 地图战役名（多个用 " / " 分隔）；非地图或无法解析时为 null */
    private String campaign;

    /** 地图章节列表；非地图时为空列表 */
    private List<ModChapterDTO> chapters;

    /** 创意工坊页面链接（addonURL0 或按工坊文件名推导）；没有时为 null */
    private String workshopUrl;

    /** 工坊 ID；没有 .meta 时为 null */
    private String workshopId;

    /** 是否有工坊新版本；仅在更新检测开启且远端更新时间更晚时为 true */
    private Boolean hasUpdate;

    /** VPK 解析失败原因；解析成功或未解析时为 null */
    private String parseError;
}
