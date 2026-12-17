package net.kick.bis.api.dto;

/*
 * 层次：API 契约层 —— BSP 世界模型包围盒。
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
public class VpkBspBoundsDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Double minX;
    private Double minY;
    private Double minZ;
    private Double maxX;
    private Double maxY;
    private Double maxZ;
}