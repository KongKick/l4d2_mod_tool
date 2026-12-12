package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：描述由游戏根目录派生出的单个 Mod 目录，供设置页展示 root / disabled / workshop 三类目录。
 * 使用方：ToolConfigResponseDTO#modDirs，由 trigger 层 ToolConfigDtoConverter 组装。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 游戏目录下自动定位的 Mod 目录
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolModDirDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 目录类型：root / disabled / workshop，与 ModLocationEnum.value 一致 */
    private String key;

    /** 目录绝对路径 */
    private String path;
}
