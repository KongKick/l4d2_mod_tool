package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：工坊标题/描述翻译请求，对应 POST /api/v1/workshop/translate。
 * 使用方：trigger 层 WorkshopController。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 工坊翻译请求。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkshopTranslateRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 待翻译文本；前端传标题或清洗后的描述 */
    private String text;
}
