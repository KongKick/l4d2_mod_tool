package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载「扫描时检测到的外部改名」，对应 GET /api/v1/mods/rename-notices。
 * 使用方：trigger 层 ModController#renameNotices，前端据此提示标签已自动迁移。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * Mod 外部改名提示。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ModRenameNoticeDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 更改前的文件名 */
    private String oldFileName;

    /** 更改后的文件名 */
    private String newFileName;

    /** 标签与隐藏状态是否已成功迁移 */
    private Boolean migrated;
}
