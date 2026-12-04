package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“设置 Mod 标签”接口的请求体，对应 POST /api/v1/mods/tags。
 * 使用方：trigger 层 ModController#setTags 校验文件名合法性后写入 domain.tagIndexStore.service.TagIndexStore（SQLite mod_tag 表），不参与 VPK 文件名。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 设置 Mod 标签请求，标签按文件名记录在本地标签索引中并持久化。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SetTagsRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 目标 .vpk 文件名 */
    private String fileName;

    /** 一级标签：地图/人物/武器/其他，或自定义；空串表示不写 */
    private String primaryTag;

    /** 二级标签列表；与一级标签都为空时清除该文件的标签索引 */
    private List<String> secondaryTags;
}
