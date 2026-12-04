package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：保存 addonlist.txt 加载顺序，作为 POST /api/v1/mods/load-order 的请求体。
 * 使用方：trigger 层 ModLoadOrderController，校验后交给领域服务写文件。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 保存加载顺序请求
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SaveModLoadOrderRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 按目标顺序排列的 VPK 文件名（仅 base name，不允许路径分隔符） */
    private List<String> fileNames;
}
