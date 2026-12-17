package net.kick.bis.api.dto;

/*
 * 层次：API 契约层 —— BSP 实体类型统计。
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
public class VpkBspClassCountDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private String className;
    private Integer count;
}