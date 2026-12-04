package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：addonlist.txt 的当前状态，作为 GET /api/v1/mods/load-order 的 Response.data。
 * 使用方：trigger 层 ModLoadOrderController，由 ModDtoConverter 从领域值对象映射。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 加载顺序响应
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ModLoadOrderResponseDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** addonlist.txt 是否存在；不存在时前端仍可打开编辑器并按当前列表生成顺序 */
    private Boolean exists;

    /** addonlist.txt 中的条目顺序（文件名，含已失效条目） */
    private List<String> order;
}
