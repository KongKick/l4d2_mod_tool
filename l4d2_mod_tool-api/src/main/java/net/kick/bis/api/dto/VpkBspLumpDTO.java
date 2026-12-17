package net.kick.bis.api.dto;

/*
 * 层次：API 契约层 —— BSP 非空 lump 概览。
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
public class VpkBspLumpDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Integer index;
    private String name;
    private Integer offset;
    private Integer length;
    private Integer version;
}