package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载冲突文件文本预览请求，对应 POST /api/v1/conflicts/text-preview。
 * 使用方：trigger 层 ConflictController#textPreview，交给 IConflictTextService#read。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 冲突文件文本预览请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConflictTextPreviewRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** VPK 绝对路径；必须位于 addons 根目录或 workshop 子目录 */
    private String vpkPath;

    /** VPK 内部相对路径（冲突检测返回的文件路径，大小写不敏感） */
    private String filePath;
}
