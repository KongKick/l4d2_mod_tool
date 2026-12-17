package net.kick.bis.api.dto;

/*
 * 层次：API 契约层 —— BSP 实体详情。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkBspEntityDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private String className;
    private String targetName;
    private String origin;
    private List<VpkBspPropertyDTO> properties;
}