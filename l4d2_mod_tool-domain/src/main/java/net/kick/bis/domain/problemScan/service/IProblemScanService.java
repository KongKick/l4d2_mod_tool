package net.kick.bis.domain.problemScan.service;

import net.kick.bis.domain.problemScan.model.aggregate.ProblemScanSession;
import net.kick.bis.types.enums.ProblemScanSubmitResultEnum;

public interface IProblemScanService {
    /**
     * 读取当前查找会话；不存在时返回 status=none 的空会话。
     *
     * @return 会话 DTO（active 由 status 推导）
     * 副作用：只读 problem_scan_session / problem_scan_item；读取失败时返回空会话并带上 message
     */
    ProblemScanSession getSession();

    /**
     * 开始查找：收集已启用的根目录 Mod，校验文件状态后执行第一轮二分。
     *
     * @param addonDir addons 根目录
     * @return 首轮会话；只有一个候选时直接返回 status=found
     * @throws IllegalArgumentException 目录为空、已有进行中会话、没有已启用 Mod、文件名重复或文件状态变化
     * @throws IllegalStateException 目标 disabled 文件已存在导致无法安全切换
     * 副作用：写 problem_scan_session / problem_scan_item；把候选集前半的 VPK 移动到 disabled/
     */
    ProblemScanSession start(String addonDir);

    /**
     * 提交本轮结果：按反馈保留一半候选并继续二分；只剩一个时恢复原状并标记为已找到。
     *
     * @param result {@link ProblemScanSubmitResultEnum#STILL_EXISTS}（仍有问题）或 {@link ProblemScanSubmitResultEnum#GONE}（已恢复正常）
     * @return 下一轮会话，或 status=found 的最终结果
     * @throws IllegalArgumentException 会话不存在/非进行中、result 为空、反馈后候选集为空
     * @throws IllegalStateException 文件移动失败或检测到重复/被修改的文件
     * 副作用：移动 addons 下 VPK；写或删除会话表；找到结果时先恢复全部原始状态
     */
    ProblemScanSession submit(ProblemScanSubmitResultEnum result);

    /**
     * 退出查找：把所有 Mod 恢复为原始启用状态并删除会话。
     *
     * @return status=restored 的会话；没有会话时返回空会话
     * @throws IllegalStateException 文件移动失败（由 setEnabled 抛出）
     * 副作用：移动 addons 下 VPK 回原始位置；逻辑删除会话与明细行
     */
    ProblemScanSession restore();

    /**
     * 通过 cmd start 调起 steam://rungameid/550 启动 L4D2（仅校验命令是否成功发起）。
     *
     * @return 启动成功返回 true
     * @throws IllegalStateException 进程启动失败
     * 副作用：启动外部进程；不校验游戏是否真的启动
     */
    boolean launchGame();
}
