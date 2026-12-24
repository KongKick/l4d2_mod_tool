package net.kick.bis.infrastructure.dao.po;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.*;

import java.time.LocalDateTime;

/**
 * 问题 Mod 排查会话表（problem_scan_session）的持久化对象。
 *
 * <p>同一时刻只允许一个进行中的会话，主键固定为 {@code current}；
 * 原先的 5 个 Mod 列表与可疑项已拆到 problem_scan_item。
 */
@Data
@SuperBuilder
@NoArgsConstructor
@AllArgsConstructor
@TableName("problem_scan_session")
public class ProblemScanSessionPO extends BasePO{

    /** 主键：固定为 current（全局唯一会话） */
    @TableId(value = "session_id", type = IdType.INPUT)
    private String sessionId;

    /** 会话状态：none / active / found / restored */
    private String status;

    /** 会话绑定的 addons 根目录绝对路径 */
    private String rootDir;

    /** 当前二分轮次，从 1 开始 */
    private Integer round;

    /** 定位到的可疑 Mod 文件名，未定位时为空 */
    private String suspiciousFileName;

    /** 面向用户的提示信息 */
    private String message;

    /** 会话开始时间（ISO-8601 字符串） */
    private String startedAt;

    /** 最近一次状态变更时间（ISO-8601 字符串） */
    private String updatedAt;
}
