package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：Mod 详情弹窗中的单个地图章节（章节代码、显示名、支持模式）。
 * 使用方：ModDetailResponseDTO 的 chapters 列表，由 trigger 层 ModDtoConverter 逐项映射。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 地图章节响应
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ModChapterDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 章节代码，如 c1m1_hotel */
    private String code;

    /** 章节显示名，如 The Hotel；缺失时等于章节代码 */
    private String title;

    /** 支持的游戏模式原始值（coop / versus / survival …），前端负责翻译展示 */
    private List<String> modes;
}
