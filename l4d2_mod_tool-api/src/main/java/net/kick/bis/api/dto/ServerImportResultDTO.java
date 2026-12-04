package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：服务器配置批量导入的统计结果，作为 /api/v1/servers/config/import-text 与 /config/import-file 的 Response.data。
 * 使用方：trigger 层 ServerController#importText / #importFile（由 ServerRegistryService 返回的记录映射）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 服务器配置导入结果
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ServerImportResultDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 新增条数 */
    private int imported;
    /** 覆盖更新条数（同地址但名称不同） */
    private int updated;
    /** 跳过条数（同地址且名称一致） */
    private int skipped;
    /** 失败条数（地址非法、缺字段） */
    private int failed;
    /** 失败原因（中文），成功时为空列表 */
    @Builder.Default
    private List<String> messages = new ArrayList<>();
}
