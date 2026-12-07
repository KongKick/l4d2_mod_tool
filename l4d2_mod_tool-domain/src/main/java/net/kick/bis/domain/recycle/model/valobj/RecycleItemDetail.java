package net.kick.bis.domain.recycle.model.valobj;

/*
 * 层次：domain 值对象（l4d2_mod_tool-domain）。
 * 职责：回收站单个条目的详情读模型，供详情接口返回基础信息与清单内专属数据。
 * 关键依赖：RecycleManifest（条目目录下的 manifest.json）。
 * 被谁调用：IRecycleBinService#detail；trigger 层 RecycleDtoConverter 映射为响应 DTO。
 * 结构说明：基础字段与列表摘要对齐；manifest 为 null 表示目录或清单缺失，此时只能展示基础信息。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import net.kick.bis.types.enums.RecycleKindEnum;

/**
 * 回收站条目详情（值对象）。
 *
 * <p>与列表摘要的区别：额外携带完整清单，能展示标签、addonlist 记录、快照元数据与条目内文件清单。
 * <p>生命周期：每次详情查询新建，不进入索引。
 * <p>线程安全：不可变结构（Lombok 数据载体），只读使用。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecycleItemDetail {

    /** 条目 ID */
    private String id;
    /** 类型：mod / snapshot / backup */
    private RecycleKindEnum kind;
    /** 展示名称：Mod 为 addoninfo 标题；快照为快照名称 */
    private String title;
    /** 原始文件名或快照 ID */
    private String originalName;
    /** 原始绝对路径 */
    private String originalPath;
    /** Mod 原位置：root / disabled / workshop；快照为 null */
    private String originalLocation;
    /** 原 addons 根目录 */
    private String originalRoot;
    /** 占用字节数 */
    private long sizeBytes;
    /** 条目内文件数 */
    private int fileCount;
    /** 回收站内目录绝对路径 */
    private String payloadDir;
    /** 移入回收站时间（ISO-8601） */
    private String deletedAt;
    /** 条目目录是否已被外部删除；true 时只能彻底删除 */
    private boolean corrupt;
    /** 损坏原因，正常为 null */
    private String error;
    /** 完整清单；目录或 manifest.json 缺失/损坏时为 null */
    private RecycleManifest manifest;
}
