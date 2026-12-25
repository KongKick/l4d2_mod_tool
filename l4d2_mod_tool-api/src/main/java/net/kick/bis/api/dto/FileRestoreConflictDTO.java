package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 嵌套 DTO。
 * 职责：描述文件恢复时检测到的冲突（当前文件内容已不是 AI 写入后的样子）。
 * 使用方：RewindFileRestoreDTO。
 */

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文件恢复冲突明细。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class FileRestoreConflictDTO {

    /** 冲突文件的绝对路径 */
    private String path;

    /** 冲突原因（例如文件已被外部修改或不存在） */
    private String reason;
}