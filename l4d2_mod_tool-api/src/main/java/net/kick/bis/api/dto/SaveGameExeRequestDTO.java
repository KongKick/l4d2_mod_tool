package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“保存自定义启动程序”接口的请求体，对应 POST /api/v1/toolConfig/gameExe。
 * 使用方：trigger 层 ToolConfigController#saveGameExe；path 为空表示恢复自动识别 left4dead2.exe。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 保存自定义游戏启动程序请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveGameExeRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 启动程序绝对路径（.exe 或 .bat）；空值表示恢复自动识别 */
    private String path;
}
