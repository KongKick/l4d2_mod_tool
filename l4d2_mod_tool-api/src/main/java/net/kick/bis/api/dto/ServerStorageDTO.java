package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：服务器“仓库”整体结构（收藏 + 最近连接），对应 GET /api/v1/servers 的 Response.data。
 * 使用方：trigger 层 ServerController#storage（由 ServerRegistryService#get 返回，本地 JSON 持久化）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 服务器仓库：收藏列表 + 最近连接
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ServerStorageDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 收藏的服务器列表，按 weight 降序排列；无收藏时为空列表（默认初始化，不返回 null） */
    @Builder.Default
    private List<SavedServerDTO> servers = new ArrayList<>();

    /** 最近连接列表，最新的在最前，同一地址只保留一条；无记录时为空列表 */
    @Builder.Default
    private List<RecentServerDTO> recent = new ArrayList<>();
}
