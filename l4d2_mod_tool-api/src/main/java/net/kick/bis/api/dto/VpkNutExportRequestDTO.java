package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：POST /api/v1/mods/vpk/export-nut 的请求体：把 .nuc 解密后导出为 .nut。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/** 导出 .nut 源码请求 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkNutExportRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** Mod 文件名 */
    private String fileName;
    /** VPK 内部条目路径（必须是 .nuc） */
    private String path;
    /** 导出目标绝对路径（必须以 .nut 结尾，由桌面端保存对话框选择） */
    private String targetPath;
    /** 可选：当前编辑会话 ID；工作区已有修改时优先导出工作区版本 */
    private String sessionId;
}