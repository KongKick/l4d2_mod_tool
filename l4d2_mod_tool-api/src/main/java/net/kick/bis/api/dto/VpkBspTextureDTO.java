package net.kick.bis.api.dto;

/*
 * 层次：API 契约层 —— BSP 引用的材质/贴图条目。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkBspTextureDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private String name;
    private Integer width;
    private Integer height;
}