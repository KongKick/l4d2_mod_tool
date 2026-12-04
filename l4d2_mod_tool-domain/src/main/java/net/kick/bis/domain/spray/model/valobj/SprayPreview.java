package net.kick.bis.domain.spray.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 喷漆预览结果，以 DataURL 形式返回缩放后的图片。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SprayPreview{
    /** 源图片完整文件名（含扩展名），仅用于前端展示，未做改名 */
    private String name;
    /** 图片内容，形如 data:image/png;base64,xxx，可直接作为 &lt;img src&gt; 使用；原图字节直接编码，未缩放 */
    private String dataUrl;
    /** 原图宽度，单位：像素（未缩放，等于图片本身宽度） */
    private int width;
    /** 原图高度，单位：像素（未缩放） */
    private int height;
}
