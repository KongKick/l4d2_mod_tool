package net.kick.bis.domain.snapshot.service;

import net.kick.bis.domain.snapshot.model.valobj.SnapshotRestorePlan;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotRestoreResult;
import net.kick.bis.domain.snapshot.model.valobj.SnapshotSummary;
import net.kick.bis.types.enums.SnapshotSortEnum;
import net.kick.bis.types.enums.SnapshotTypeEnum;

import java.nio.file.Path;
import java.util.List;

/**
 * Mod 快照领域服务：快照的创建、列表、改名、删除，以及恢复计划与恢复执行（filename / full 两类快照）。
 */
public interface ISnapshotService {

    /**
     * 返回快照根目录（不保证已存在）。
     *
     * @return 快照根目录路径
     * 副作用：无（不创建目录）
     */
    Path snapshotRoot();

    /**
     * 列出全部快照（兼容旧调用：按创建时间倒序）。
     *
     * @return 快照摘要；清单损坏的目录以 corrupt=true 返回而非整体失败
     * @throws IllegalStateException 读取快照根目录失败
     * 副作用：只读目录，并递归统计每个快照目录的体积
     */
    List<SnapshotSummary> list();

    /**
     * 列出全部快照，并按指定字段与方向排序。
     *
     * @param sort      排序字段：名称 / 创建时间 / 更新时间；null 按创建时间
     * @param ascending true 正序 / false 倒序；时间缺失的条目固定排最后
     * @return 快照摘要；清单损坏的目录以 corrupt=true 返回而非整体失败
     * @throws IllegalStateException 读取快照根目录失败
     * 副作用：只读目录，并递归统计每个快照目录的体积
     */
    List<SnapshotSummary> list(SnapshotSortEnum sort, boolean ascending);

    /**
     * 创建快照：在临时目录生成清单与 payload 后原子移动到正式目录，失败时清理临时目录。
     *
     * @param addonsRoot addons 根目录
     * @param name       快照名称（会被清洗：非法字符替换、限长 80）
     * @param type       快照类型（仅文件名 / 完整文件）
     * @return 新建快照的摘要
     * @throws IllegalArgumentException 名称非法
     * @throws IllegalStateException 创建/写盘/移动失败
     * 副作用：在快照根目录创建 snap_ 前缀目录；full 类型会读取 addons 文件并写 payload.zip
     */
    SnapshotSummary create(Path addonsRoot, String name, SnapshotTypeEnum type);

    /**
     * 重命名快照（只修改 manifest 中的 name，不移动目录）。
     *
     * @param id   快照 ID
     * @param name 新名称（会被清洗）
     * @throws IllegalArgumentException ID 非法/快照不存在/名称非法
     * @throws IllegalStateException 读取或写入清单失败
     * 副作用：覆盖写 manifest.json
     */
    void rename(String id, String name);

    /**
     * 把快照目录从快照根目录移出到指定位置，并删除索引。
     *
     * <p>供回收站使用：目录被移走后快照列表不再显示该条目。
     *
     * @param id        快照 ID
     * @param targetDir 目标目录（已存在，且不能与快照目录相同）
     * @throws IllegalArgumentException ID 非法/快照不存在
     * @throws IllegalStateException    移动失败
     * 副作用：移动磁盘目录；逻辑删除 snapshot 索引
     */
    void detach(String id, Path targetDir);

    /**
     * 把快照目录移回快照根目录，并按 manifest 重建索引。
     *
     * @param sourceDir 移入时的快照目录
     * @param targetId  目标快照 ID（目录名）
     * @throws IllegalArgumentException 清单非法或目标已存在
     * @throws IllegalStateException    移动失败
     * 副作用：移动磁盘目录；写入 snapshot 索引
     */
    void attach(Path sourceDir, String targetId);

    /**
     * 读取快照摘要（不移动目录）。
     *
     * @param id 快照 ID
     * @return 摘要；目录或清单不存在时抛出异常
     * @throws IllegalArgumentException ID 非法/快照不存在
     * 副作用：只读目录并统计体积
     */
    SnapshotSummary summaryOf(String id);

    /**
     * 生成恢复计划：只比对文件，不修改磁盘；返回每个文件的操作与阻断项。
     *
     * @param addonsRoot addons 根目录
     * @param id         快照 ID
     * @return 计划（executable = 无阻断项），含 skip/enable/restore/disable/missing 各类动作
     * @throws IllegalArgumentException ID 非法/快照不存在/清单文件名非法/清单类型未知
     * @throws IllegalStateException 读取清单、读取目录或备份包失败
     * 副作用：只读（会计算现有文件哈希、枚举 zip 条目）
     */
    SnapshotRestorePlan plan(Path addonsRoot, String id);

    /**
     * 按计划执行恢复：覆盖前先备份到 .restore-backup，任一步失败则逆序回滚。
     *
     * @param addonsRoot addons 根目录
     * @param id         快照 ID
     * @return 恢复统计（启用/禁用/还原/缺失数与逐条消息）
     * @throws IllegalArgumentException ID 非法/快照不存在
     * @throws IllegalStateException 计划不可执行（含阻断项）或执行失败（已尝试回滚）
     * 副作用：移动/覆盖 addons 下 VPK 与伴随文件，full 类型可能覆盖 addonlist.txt
     */
    SnapshotRestoreResult restore(Path addonsRoot, String id);
}
