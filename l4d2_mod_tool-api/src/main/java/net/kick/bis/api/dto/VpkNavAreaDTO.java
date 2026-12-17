package net.kick.bis.api.dto;

/*
 * 层次：API 契约层 —— NAV 单个导航区域摘要。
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
public class VpkNavAreaDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;
    private Double minX;
    private Double minY;
    private Double maxX;
    private Double maxY;
    private Double z;
    private Long attributes;
    private Long spawnFlags;
    private Integer connectionCount;
    private Integer connectionMask;
    private Integer hidingSpotCount;
    private Integer placeId;
}