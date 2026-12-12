package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“保存游戏根目录”接口的请求体，对应 POST /api/v1/toolConfig/gameDir。
 * 使用方：trigger 层 ToolConfigController#saveGameDir，校验游戏根目录下的 left4dead2/addons 后写入 game_dir 与派生 addon_dir。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 保存 L4D2 游戏根目录请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveGameDirRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 待保存的游戏根目录绝对路径（包含 left4dead2 文件夹） */
    private String path;
}
