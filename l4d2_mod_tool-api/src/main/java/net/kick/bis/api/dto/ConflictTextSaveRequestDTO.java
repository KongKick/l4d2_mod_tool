package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载冲突文件文本保存请求，对应 POST /api/v1/conflicts/text-save。
 * 使用方：trigger 层 ConflictController#textSave，交给 IConflictTextService#save。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 冲突文件文本保存请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConflictTextSaveRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** VPK 绝对路径；必须位于 addons 根目录或 workshop 子目录 */
    private String vpkPath;

    /** VPK 内部相对路径（取文本预览返回的 filePath，保留原始大小写） */
    private String filePath;

    /** 编辑器中的完整文本（换行统一为 LF） */
    private String content;

    /** 保存回写使用的编码标识：utf-8 / utf-8-bom / utf-16le / utf-16be / gb18030 */
    private String encoding;

    /** 保存回写使用的换行方式：crlf / lf */
    private String newline;
}