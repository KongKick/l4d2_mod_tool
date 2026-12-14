package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 请求 DTO。
 * 职责：按工坊 ID 移出稍后再看，作为 POST /api/v1/workshop/watch-later/delete 的请求体。
 * 使用方：trigger 层 WatchLaterController#delete；与 WatchLaterItemDTO 分离，避免请求带上无关快照字段。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 移出稍后再看的请求体。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WatchLaterIdRequestDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 工坊物品 ID，必填 */
    private String publishedFileId;
}