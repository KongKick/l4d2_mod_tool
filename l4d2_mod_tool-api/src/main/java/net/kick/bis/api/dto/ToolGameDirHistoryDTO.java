package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载游戏根目录历史记录，作为 ToolConfigResponseDTO.gameDirHistory 的元素。
 * 使用方：trigger 层 ToolConfigDtoConverter 映射；前端设置页历史弹窗展示。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 游戏根目录历史记录。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ToolGameDirHistoryDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 游戏根目录绝对路径 */
    private String path;

    /** 选择时间，epoch 毫秒 */
    private Long selectedAt;
}
