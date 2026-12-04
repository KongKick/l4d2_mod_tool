package net.kick.bis.domain.problemScan.model.aggregate;

/*
 * 文件职责：问题 Mod 二分查找会话的聚合根，持有五组条目并维护它们之间的一致性。
 * 所属领域：problemScan（问题 Mod 二分查找）。
 * 关键依赖：ProblemScanItem（聚合内部实体）、ProblemScanStatusEnum、ProblemScanSubmitResultEnum。
 * 被谁调用：ProblemScanService（仓储读写与磁盘操作）、ProblemScanDtoConverter（映射为 DTO）。
 * 数据来源：ProblemScanService 在开始时用已启用的 Mod 实体构建。
 * 结构说明：聚合边界内包含 5 组 ProblemScanItem；对外只暴露聚合根，外部不得单独操作某组条目。
 */

import lombok.Getter;
import net.kick.bis.domain.problemScan.model.entity.ProblemScanItem;
import net.kick.bis.types.enums.ProblemScanStatusEnum;
import net.kick.bis.types.enums.ProblemScanSubmitResultEnum;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 问题 Mod 查找会话（聚合根）
 *
 * <p>为什么这里需要聚合：五组条目之间存在**必须同时成立**的关系——
 * <ul>
 *   <li>{@code round} 是第 N 轮，{@code currentDisabled} 就必须是第 N 轮真正被移走的文件</li>
 *   <li>{@code appliedDisabled} 必须等于「原始启用集 − 本轮保留启用集」</li>
 *   <li>{@code suspiciousMod} 非空时，状态必须是 FOUND</li>
 * </ul>
 * 原先这些关系由服务层用连续四行 setter 维护，漏写一行就会留下不一致的会话，
 * 导致「恢复原状」把文件还原到错误位置。把它们收进聚合根，
 * 任何一次状态推进都只经过一个方法，不变量在方法内部保证。
 *
 * <p>职责边界：只做内存中的状态流转与不变量校验，**不碰磁盘、不碰仓储**。
 * 文件的实际移动由 ProblemScanService 按聚合根给出的 {@link #getAppliedDisabled()} 执行。
 *
 * <p>生命周期：每次请求从仓储加载或新建；保存时整体覆盖。
 * <p>线程安全：否（会话是可变聚合），并发提交需由服务层加锁。
 * <p>可变状态：全部字段随轮次推进变化；sessionId 固定为全局单例。
 */
@Getter
public class ProblemScanSession {

    /** 聚合根的全局标识：单机会话，固定一个 */
    public static final String SESSION_ID = "current";

    /** 会话状态：NONE（未开始）/ ACTIVE（进行中）/ FOUND（已定位）/ RESTORED（已恢复） */
    private ProblemScanStatusEnum status;

    /** 会话绑定的 addons 根目录绝对路径；提交时与当前配置比对，避免误改其他目录 */
    private final String rootDir;

    /** 当前二分轮次，从 1 开始；未开始时为 0 */
    private int round;

    /** 会话开始时处于启用状态的全部文件快照，用于最终恢复原状 */
    private final List<ProblemScanItem> originalEnabled;

    /** 本轮待二分的候选文件集合（原启用集合按轮次不断折半筛选） */
    private List<ProblemScanItem> currentCandidates;

    /** 本轮被禁用的一半文件（实际已移入 addons/disabled） */
    private List<ProblemScanItem> currentDisabled;

    /** 本轮仍保持启用的另一半文件 */
    private List<ProblemScanItem> currentEnabled;

    /** 相对原始启用集合，当前实际处于禁用状态的所有文件；恢复接口据此回滚 */
    private List<ProblemScanItem> appliedDisabled;

    /** 定位到的可疑 Mod（status=FOUND 时非空） */
    private ProblemScanItem suspiciousMod;

    /** 会话开始时间，ISO-8601 带偏移量字符串 */
    private final String startedAt;

    /** 最近一次状态变更时间 */
    private String updatedAt;

    /** 面向用户的提示信息，无提示时为 null */
    private String message;

    /**
     * 创建会话聚合（内部使用，外部请用 {@link #start} 或 {@link #empty}）。
     *
     * @param rootDir         addons 根目录
     * @param startedAt       开始时间
     * @param originalEnabled 原始启用集合，会被拷贝
     */
    private ProblemScanSession(String rootDir, String startedAt, List<ProblemScanItem> originalEnabled) {
        this.status = ProblemScanStatusEnum.ACTIVE;
        this.rootDir = rootDir;
        this.round = 0;
        this.originalEnabled = new ArrayList<>(originalEnabled);
        this.currentCandidates = new ArrayList<>();
        this.currentDisabled = new ArrayList<>();
        this.currentEnabled = new ArrayList<>();
        this.appliedDisabled = new ArrayList<>();
        this.startedAt = startedAt;
        this.updatedAt = startedAt;
    }

    /**
     * 从仓储还原会话（仅限 infrastructure 适配器使用）。
     *
     * <p>还原时不做业务校验：库里可能存有历史数据，校验失败会让人打不开界面。
     *
     * @param status           状态
     * @param rootDir          addons 根目录
     * @param round            轮次
     * @param originalEnabled  原始启用集合
     * @param currentCandidates 当前候选
     * @param currentDisabled  本轮禁用
     * @param currentEnabled   本轮启用
     * @param appliedDisabled  已禁用集合
     * @param suspiciousMod    可疑 Mod，可为 null
     * @param startedAt        开始时间
     * @param updatedAt        更新时间
     * @param message          提示信息
     * @return 还原后的聚合根
     */
    public static ProblemScanSession restore(ProblemScanStatusEnum status, String rootDir, int round,
                                             List<ProblemScanItem> originalEnabled,
                                             List<ProblemScanItem> currentCandidates,
                                             List<ProblemScanItem> currentDisabled,
                                             List<ProblemScanItem> currentEnabled,
                                             List<ProblemScanItem> appliedDisabled,
                                             ProblemScanItem suspiciousMod,
                                             String startedAt, String updatedAt, String message) {
        ProblemScanSession session = new ProblemScanSession(rootDir, startedAt, safe(originalEnabled));
        session.status = status == null ? ProblemScanStatusEnum.NONE : status;
        session.round = round;
        session.currentCandidates = safe(currentCandidates);
        session.currentDisabled = safe(currentDisabled);
        session.currentEnabled = safe(currentEnabled);
        session.appliedDisabled = safe(appliedDisabled);
        session.suspiciousMod = suspiciousMod;
        session.updatedAt = updatedAt;
        session.message = message;
        return session;
    }

    /**
     * 空会话：未开始任何查找时对外展示用。
     *
     * @return status=NONE 的空聚合
     */
    public static ProblemScanSession empty() {
        ProblemScanSession session = new ProblemScanSession(null, null, List.of());
        session.status = ProblemScanStatusEnum.NONE;
        return session;
    }

    /**
     * 开始一个新的查找会话，并推进到第一轮。
     *
     * @param rootDir   addons 根目录
     * @param startedAt 开始时间（ISO-8601）
     * @param enabled   当前已启用的根目录 Mod，不能为空
     * @return 已推进到第一轮的聚合根；只有一个候选时直接为 FOUND
     * @throws IllegalArgumentException enabled 为空时
     */
    public static ProblemScanSession start(String rootDir, String startedAt, List<ProblemScanItem> enabled) {
        if (enabled == null || enabled.isEmpty()) {
            throw new IllegalArgumentException("当前没有已启用的根目录 Mod，无法开始查找");
        }
        ProblemScanSession session = new ProblemScanSession(rootDir, startedAt, enabled);
        session.currentCandidates = sortByKey(enabled);
        if (session.currentCandidates.size() == 1) {
            session.conclude(session.currentCandidates.get(0), "当前只有一个可疑 Mod");
            return session;
        }
        session.prepareRound();
        return session;
    }

    /**
     * 接受用户反馈并推进下一轮；候选只剩一个时收敛为 FOUND。
     *
     * <p>这是聚合唯一的状态推进入口，内部同步维护 round / currentDisabled / currentEnabled /
     * appliedDisabled / suspiciousMod 的关系，避免服务层逐字段赋值漏写。
     *
     * @param result 用户反馈
     * @return 推进后的聚合根（自身），便于链式调用
     * @throws IllegalArgumentException 会话非进行中、反馈为空或候选集为空
     */
    public ProblemScanSession accept(ProblemScanSubmitResultEnum result) {
        requireActive();
        if (result == null) {
            throw new IllegalArgumentException("未知的查找结果：null");
        }
        List<ProblemScanItem> next = sortByKey(
                result == ProblemScanSubmitResultEnum.STILL_EXISTS ? currentEnabled : currentDisabled);
        if (next.isEmpty()) {
            throw new IllegalArgumentException("当前反馈无法继续缩小范围，请退出查找后重新开始");
        }
        currentCandidates = next;
        if (next.size() == 1) {
            conclude(next.get(0), null);
            return this;
        }
        prepareRound();
        return this;
    }

    /**
     * 结束查找：标记状态并清空本轮临时集合，但保留 originalEnabled 与 suspiciousMod。
     *
     * @param suspicious 定位到的可疑 Mod
     * @param hint       提示信息，可为 null
     */
    private void conclude(ProblemScanItem suspicious, String hint) {
        this.status = ProblemScanStatusEnum.FOUND;
        this.suspiciousMod = suspicious;
        this.currentCandidates = new ArrayList<>(List.of(suspicious));
        this.currentDisabled = new ArrayList<>();
        this.currentEnabled = new ArrayList<>();
        this.appliedDisabled = new ArrayList<>();
        if (hint != null) {
            this.message = hint;
        }
    }

    /**
     * 执行一轮切分：候选前一半禁用、后一半保留。
     *
     * <p>内部同时维护 appliedDisabled = 原始启用集 − 本轮保留启用集，
     * 保证「点了恢复就能回到初始状态」这一不变量始终成立。
     */
    private void prepareRound() {
        round += 1;
        List<ProblemScanItem> candidates = sortByKey(currentCandidates);
        int disableCount = candidates.size() / 2;
        // 候选为 2~3 时向下取整会得到 1；为 1 时不会进入本方法
        if (disableCount == 0 && candidates.size() > 1) {
            disableCount = 1;
        }
        currentDisabled = new ArrayList<>(candidates.subList(0, disableCount));
        currentEnabled = new ArrayList<>(candidates.subList(disableCount, candidates.size()));
        appliedDisabled = exceptKeys(originalEnabled, currentEnabled);
    }

    /**
     * 退出查找：标记为已恢复，并清空本轮临时集合。
     *
     * <p>实际文件回滚由服务层按 {@link #getOriginalEnabled()} 执行。
     */
    public void markRestored() {
        this.status = ProblemScanStatusEnum.RESTORED;
        this.currentDisabled = new ArrayList<>();
        this.currentEnabled = new ArrayList<>();
        this.appliedDisabled = new ArrayList<>();
    }

    /**
     * 校验会话可以继续推进。
     *
     * @throws IllegalArgumentException 状态不是进行中时
     */
    public void requireActive() {
        if (status != ProblemScanStatusEnum.ACTIVE) {
            throw new IllegalArgumentException("问题 Mod 查找未处于进行中");
        }
    }

    /**
     * 是否处于进行中（供前端判断，由 status 派生）。
     *
     * @return ACTIVE 时返回 true
     */
    public boolean isActive() {
        return status == ProblemScanStatusEnum.ACTIVE;
    }

    /**
     * 是否已定位到可疑 Mod。
     *
     * @return FOUND 时返回 true
     */
    public boolean isFound() {
        return status == ProblemScanStatusEnum.FOUND;
    }

    /**
     * 刷新更新时间。
     *
     * @param updatedAt ISO-8601 字符串
     */
    public void touch(String updatedAt) {
        this.updatedAt = updatedAt;
    }

    /**
     * 写入提示信息。
     *
     * @param message 提示文案，可为 null
     */
    public void changeMessage(String message) {
        this.message = message;
    }

    /**
     * 按当前候选集重新记录路径（文件移动后调用）。
     *
     * <p>聚合根不碰磁盘，由服务层解析出新路径后回调本方法。
     *
     * @param name 文件名
     * @param path 新路径
     */
    public void updatePath(String name, String path) {
        for (List<ProblemScanItem> list : allItemLists()) {
            for (ProblemScanItem item : list) {
                if (item.getCacheKey().equals(name.toLowerCase(Locale.ROOT))) {
                    item.updatePath(path);
                }
            }
        }
        if (suspiciousMod != null && suspiciousMod.getCacheKey().equals(name.toLowerCase(Locale.ROOT))) {
            suspiciousMod.updatePath(path);
        }
    }

    /** 全部条目列表，用于遍历刷新 */
    private List<List<ProblemScanItem>> allItemLists() {
        List<List<ProblemScanItem>> lists = new ArrayList<>();
        lists.add(originalEnabled);
        lists.add(currentCandidates);
        lists.add(currentDisabled);
        lists.add(currentEnabled);
        lists.add(appliedDisabled);
        return lists;
    }

    /**
     * 判重：同一会话内不允许出现同名文件（不区分大小写）。
     *
     * @return 出现重复时返回 true
     */
    public boolean hasDuplicateNames() {
        Set<String> seen = new HashSet<>();
        for (ProblemScanItem item : currentCandidates) {
            if (!seen.add(item.getCacheKey())) {
                return true;
            }
        }
        return false;
    }

    private static List<ProblemScanItem> safe(List<ProblemScanItem> items) {
        return items == null ? new ArrayList<>() : new ArrayList<>(items);
    }

    /** 按文件名（小写）排序，保证二分结果对用户可预期 */
    private static List<ProblemScanItem> sortByKey(List<ProblemScanItem> items) {
        List<ProblemScanItem> sorted = safe(items);
        sorted.sort(Comparator.comparing(ProblemScanItem::getCacheKey));
        return sorted;
    }

    /** 返回 items 中不在 except 里的条目（按小写文件名比对） */
    private static List<ProblemScanItem> exceptKeys(List<ProblemScanItem> items, List<ProblemScanItem> except) {
        Set<String> excluded = new LinkedHashSet<>();
        for (ProblemScanItem item : except) {
            excluded.add(item.getCacheKey());
        }
        List<ProblemScanItem> result = new ArrayList<>();
        for (ProblemScanItem item : items) {
            if (!excluded.contains(item.getCacheKey())) {
                result.add(item);
            }
        }
        return sortByKey(result);
    }
}
