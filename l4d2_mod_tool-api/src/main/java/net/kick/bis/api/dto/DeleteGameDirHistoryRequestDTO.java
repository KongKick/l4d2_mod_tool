package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载删除一条游戏根目录历史记录的请求参数。
 * 使用方：trigger 层 ToolConfigController#deleteGameDirHistory。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 删除游戏根目录历史记录请求。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeleteGameDirHistoryRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 要删除的游戏根目录绝对路径 */
    private String path;
}
