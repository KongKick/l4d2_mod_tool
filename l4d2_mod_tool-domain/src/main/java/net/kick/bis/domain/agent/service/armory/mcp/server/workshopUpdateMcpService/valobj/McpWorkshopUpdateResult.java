package net.kick.bis.domain.agent.service.armory.mcp.server.workshopUpdateMcpService.valobj;

/*
 * 层次：AI Agent 本地工具返回对象（l4d2_mod_tool-domain）。
 * 职责：一次本地工坊 Mod 更新检测的结果快照（检查与标记，不自动下载）。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 工坊 Mod 更新检测结果。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class McpWorkshopUpdateResult {

    /** 是否真正执行了检测；开关关闭或没有候选 Mod 时为 false */
    private boolean checked;
    /** 参与检测的本地 Mod 数 */
    private int checkedCount;
    /** 需要更新的 Mod 数 */
    private int updateCount;
    /** 远端查不到或已下架的 Mod 数 */
    private int unavailableCount;
    /** 检测失败数；上游整体失败时等于候选数 */
    private int failedCount;
    /** 有更新的 VPK 文件名列表 */
    @Builder.Default
    private List<String> files = new ArrayList<>();
    /** 检测完成时间（RFC3339 字符串） */
    private String checkedAt;
    /** 检测完成时间（epoch 毫秒） */
    private Long checkedAtMillis;
    /** 面向用户的说明；成功时可为空 */
    private String message;
}