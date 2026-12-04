package net.kick.bis.domain.snapshot.adapter.repository;

import net.kick.bis.domain.snapshot.model.valobj.SnapshotSummary;

import java.util.List;

/**
 * 快照索引仓储端口（domain 层）。
 *
 * <p>快照目录与 payload.zip 始终留在磁盘，本仓储只索引 manifest 的摘要信息，
 * 让列表接口不必逐目录读取清单并递归统计体积。
 *
 * <p>实现位于 infrastructure，使用 SQLite 的 snapshot 表。
 * 以快照 ID（目录名）为主键，目录被删除后由 {@link #findAll()} 与磁盘比对清理。
 */
public interface ISnapshotIndexRepository {

    /**
     * 查询全部快照索引。
     *
     * @return 按创建时间倒序的列表，无数据时返回空列表
     * 副作用：只读 snapshot 表
     */
    List<SnapshotSummary> findAll();

    /**
     * 写入或更新单个快照索引。
     *
     * @param summary 快照摘要，id 必填
     * 副作用：写入 snapshot 表的一行
     */
    void upsert(SnapshotSummary summary);

    /**
     * 删除快照索引。
     *
     * @param id 快照 ID
     * 副作用：逻辑删除 snapshot 表的一行
     */
    void delete(String id);

    /**
     * 删除不在给定 ID 集合中的索引，用于清理已被手工删除的目录。
     *
     * @param keepIds 需要保留的快照 ID
     * 副作用：逻辑删除 snapshot 表中的多余行
     */
    void deleteExcept(List<String> keepIds);
}
