package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应嵌套 DTO。
 * 职责：问题 Mod 二分查找会话中的“候选文件”条目，被 ProblemScanSessionDTO 的多个列表字段复用。
 * 使用方：trigger 层 ProblemScanController（/api/v1/tools/problem-scan/*）；数据由 domain.problemScan.service.ProblemScanService#toItem
 *        从 domain 的 ModEntity 转换而来。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 问题 Mod 排查中的单个 Mod 条目，包含文件信息与标签。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProblemScanItemDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    // TODO(重构): ProblemScanItemDTO 与 domain 的 ModEntity 字段高度重复（fileName→name、sizeBytes→size），仅在 ProblemScanService#toItem 手写映射，建议抽取公共模型。

    /** .vpk 文件名（含扩展名），作为二分查找中的唯一键（服务端按小写判重） */
    private String name;
    /** 文件绝对路径：启用时在 addons 根目录，禁用后在 addons/disabled 下，恢复时会按此校验 */
    private String path;
    /** 文件大小，单位：字节；来自 ModEntity#fileSize */
    private Long size;
    /** 最后修改时间，单位：epoch 毫秒；用于校验文件是否被外部改动 */
    private Long lastModified;
    /** Mod 标题（addoninfo.txt 的 addontitle）；取不到时回退为文件名 */
    private String title;
    /** 一级标签（地图/人物/武器/其他），来自 VPK 自动识别结果 */
    private String primaryTag;
    /** 二级标签列表（角色名、武器类型、战役名等），无标签时为空列表 */
    private List<String> secondaryTags;
}
