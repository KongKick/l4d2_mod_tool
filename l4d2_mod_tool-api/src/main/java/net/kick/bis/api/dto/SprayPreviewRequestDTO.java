package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：承载“喷漆图片预览”接口的请求体，对应 POST /api/v1/tools/spray/preview。
 * 使用方：trigger 层 SprayController#preview，参数透传给 SprayService#preview。
 */

import lombok.Data;

import java.io.Serializable;

/**
 * 喷漆：读取本地图片用于预览
 */
@Data
public class SprayPreviewRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 本地图片绝对路径，必填；服务端读取后转为 base64 DataURL，超过 25MB 会被拒绝 */
    private String path;
}
