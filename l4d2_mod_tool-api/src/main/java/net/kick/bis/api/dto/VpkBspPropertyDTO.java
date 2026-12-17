package net.kick.bis.api.dto;

/*
 * 层次：API 契约层 —— BSP 实体或 worldspawn 的键值属性。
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
public class VpkBspPropertyDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    private String name;
    private String value;
}