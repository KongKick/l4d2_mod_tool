package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：Mod 管理列表项，作为 GET /api/v1/mods 的 Response.data 列表元素。
 * 使用方：trigger 层 ModController#list，由 domain 的 ModEntity 逐字段映射，并用 domain.tagIndexStore.service.TagIndexStore 中的标签覆盖自动识别标签。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * Mod 列表项响应
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ModInfoResponseDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    // 字段与 domain 的 ModEntity 一一对应，映射写在 trigger.http.converter.ModDtoConverter，两侧改名需要同步。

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

    /** 工坊 ID；没有 .meta 时为 null */
    private String workshopId;

    /** 是否有工坊新版本；仅在更新检测开启且远端更新时间更晚时为 true */
    private Boolean hasUpdate;

    /** VPK 解析失败原因；解析成功或未解析时为 null */
    private String parseError;
}
