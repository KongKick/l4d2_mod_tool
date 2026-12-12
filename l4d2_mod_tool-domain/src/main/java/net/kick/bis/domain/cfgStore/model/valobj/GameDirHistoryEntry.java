package net.kick.bis.domain.cfgStore.model.valobj;

/*
 * 层次：领域模型值对象（l4d2_mod_tool-domain）—— 本地工具配置。
 * 职责：记录一次游戏根目录选择，作为 app_config 中 game_dir_history 的一个元素。
 * 使用方：ToolConfigStore 读写历史；Controller/Converter 转换为 API DTO。
 */

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 游戏根目录历史记录。
 *
 * <p>该对象会以 JSON 数组形式写入 app_config 的 game_dir_history 配置项，
 * 字段名属于磁盘契约，改名视为不兼容变更。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class GameDirHistoryEntry {

    /** 游戏根目录绝对路径 */
    private String path;

    /** 选择时间，epoch 毫秒 */
    private Long selectedAt;
}
