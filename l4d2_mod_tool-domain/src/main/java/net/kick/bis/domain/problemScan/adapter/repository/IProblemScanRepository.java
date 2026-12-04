package net.kick.bis.domain.problemScan.adapter.repository;

import net.kick.bis.domain.problemScan.model.aggregate.ProblemScanSession;

/**
 * 问题 Mod 排查会话的仓储端口（domain 层）。
 *
 * <p>实现位于 infrastructure，使用 SQLite 的 problem_scan_session / problem_scan_item 两张表；
 * domain 不感知 MyBatis-Plus 与表结构。全局只保留一个会话。
 *
 * <p>仓储只负责「整份聚合」的读写：不允许单独保存聚合内的某个条目，
 * 否则会破坏五组条目之间的一致性。
 */
public interface IProblemScanRepository {

    /**
     * 读取当前会话聚合。
     *
     * @return 会话聚合；不存在返回 null
     * 副作用：只读两张表
     */
    ProblemScanSession find();

    /**
     * 整体覆盖保存会话聚合（先软删旧明细再写新明细）。
     *
     * @param session 会话聚合
     * 副作用：写入或更新 problem_scan_session，并重写 problem_scan_item 的全部明细行
     */
    void save(ProblemScanSession session);

    /**
     * 删除当前会话及其全部明细。
     * 副作用：逻辑删除两张表中的相关行
     */
    void delete();

    /**
     * @return 是否已经存在任意会话数据，用于一次性 JSON 迁移判断
     */
    boolean isEmpty();
}
