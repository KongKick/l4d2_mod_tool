package net.kick.bis.api.dto;

/*
 * 层次：API 契约层 —— NAV 梯子条目摘要。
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
public class VpkNavLadderDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;
    private Double width;
    private Double length;
    private Double topX;
    private Double topY;
    private Double topZ;
    private Double bottomX;
    private Double bottomY;
    private Double bottomZ;
    private Integer direction;
    private Long topForwardArea;
    private Long topLeftArea;
    private Long topRightArea;
    private Long topBehindArea;
    private Long bottomArea;
}