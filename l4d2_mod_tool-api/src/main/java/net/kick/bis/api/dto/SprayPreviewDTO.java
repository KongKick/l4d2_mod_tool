package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：承载“喷漆预览”接口的响应数据，对应 POST /api/v1/tools/spray/preview 的 Response.data。
 * 使用方：trigger 层 SprayController#preview（由 SprayService#preview 返回）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 喷漆预览结果，以 DataURL 形式返回缩放后的图片。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SprayPreviewDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 源图片完整文件名（含扩展名），仅用于前端展示，未做改名 */
    private String name;
    /** 图片内容，形如 data:image/png;base64,xxx，可直接作为 &lt;img src&gt; 使用；原图字节直接编码，未缩放 */
    private String dataUrl;
    /** 原图宽度，单位：像素（未缩放，等于图片本身宽度） */
    private int width;
    /** 原图高度，单位：像素（未缩放） */
    private int height;
}
