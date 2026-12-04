package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“解析工坊链接/ID”接口的请求体，对应 POST /api/v1/workshop/parse。
 * 使用方：trigger 层 WorkshopController#parse 校验非空后交给 WorkshopService#parse。
 */

import lombok.Data;

import java.io.Serializable;

/**
 * 工坊解析请求：支持完整链接、纯 ID，以及逗号/换行分隔的多个 ID
 */
@Data
public class WorkshopParseRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 用户输入的原始文本，必填；支持完整工坊链接、单个纯 ID、逗号或换行分隔的多个 ID，由服务层负责拆分 */
    private String input;
}
