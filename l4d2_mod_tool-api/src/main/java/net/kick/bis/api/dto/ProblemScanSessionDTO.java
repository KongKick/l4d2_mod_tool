package net.kick.bis.api.dto;

/*
 * 层次：API 契约层（l4d2_mod_tool-api）—— 响应 DTO。
 * 职责：问题 Mod 二分查找的会话状态，是 GET /session、POST /start、/submit、/restore 四个接口的统一响应体。
 * 使用方：trigger 层 ProblemScanController；状态由 domain.problemScan.model.aggregate.ProblemScanSession（聚合根）维护，
 *         持久化在 SQLite 的 problem_scan_session / problem_scan_item 表。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.List;

/**
 * 问题 Mod 查找（二分法）会话
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class ProblemScanSessionDTO implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 是否处于进行中：由 status == "active" 派生，仅供前端判断，不以入参形式使用 */
    private boolean active;
    /** 会话状态：none（未开始）/ active（进行中）/ found（已定位可疑 Mod）/ restored（已恢复原状） */
    private String status;
    /** 会话绑定的 addons 根目录绝对路径；提交时若当前配置目录与之不同会拒绝，避免误改其他目录 */
    private String rootDir;
    /** 当前二分轮次，从 1 开始计数；未开始时为 0 */
    private int round;
    /** 会话开始时处于启用状态的全部文件快照，用于最终恢复原状 */
    private List<ProblemScanItemDTO> originalEnabled;
    /** 本轮待二分的候选文件集合（原启用集合按轮次不断折半筛选） */
    private List<ProblemScanItemDTO> currentCandidates;
    /** 本轮被禁用的一半文件（实际已移入 addons/disabled） */
    private List<ProblemScanItemDTO> currentDisabled;
    /** 本轮仍保持启用的另一半文件 */
    private List<ProblemScanItemDTO> currentEnabled;
    /** 相对原始启用集合，当前实际处于禁用状态的所有文件；恢复接口据此回滚 */
    private List<ProblemScanItemDTO> appliedDisabled;
    /** 定位到的可疑 Mod（status=found 时非空），正常情况下即 currentCandidates 的最后一个 */
    private ProblemScanItemDTO suspiciousMod;
    /** 会话开始时间，ISO-8601 带偏移量字符串（OffsetDateTime.toString()） */
    private String startedAt;
    /** 最近一次状态变更时间，格式同 startedAt */
    private String updatedAt;
    /** 面向用户的提示信息（如“当前只有一个可疑 Mod”），无提示时为 null */
    private String message;
}
