package net.kick.bis.domain.agent.service.armory.mcp.server.snapshotMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：Mod 快照摘要视图。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 快照摘要。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpSnapshotSummary {

    /** 快照 ID（快照目录名），后续改名/恢复计划/恢复均以此定位 */
    private String id;
    /** 用户可见名称 */
    private String name;
    /** 类型：filename（仅文件名）/ full（完整文件） */
    private String type;
    /** 类型中文描述 */
    private String typeDesc;
    /** 创建时间（ISO-8601） */
    private String createdAt;
    /** 最后更新时间（yyyy-MM-dd HH:mm 本地时间） */
    private String updatedAt;
    /** 创建时使用的 addons 根目录 */
    private String sourceRoot;
    /** 记录的 VPK 条目数 */
    private Integer itemCount;
    /** 快照目录占用字节数 */
    private Long totalBytes;
    /** 是否包含 addonlist.txt 快照 */
    private boolean hasAddonList;
    /** 清单是否损坏 */
    private boolean corrupt;
    /** 损坏或读取失败原因 */
    private String error;
}