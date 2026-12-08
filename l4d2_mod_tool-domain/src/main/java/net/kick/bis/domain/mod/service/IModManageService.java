package net.kick.bis.domain.mod.service;

import net.kick.bis.domain.mod.model.entity.ModEntity;
import net.kick.bis.domain.mod.model.valobj.BatchOpResult;
import net.kick.bis.domain.mod.model.valobj.ModMoveResult;
import net.kick.bis.types.enums.ModSortEnum;

import java.io.IOException;
import java.util.List;

public interface IModManageService {

    /**
     * 扫描 addons 下三个位置：
     * 根目录 = 启用，disabled/ = 禁用，workshop/ = 创意工坊（游戏加载，但需先转移才能启停）
     *
     * @param addonDir addons 目录绝对路径
     * @return 按文件名（不区分大小写）排序的 Mod 实体列表
     * @throws IllegalArgumentException addons 目录不存在
     * @throws java.io.UncheckedIOException 目录无法读取
     * 副作用：缓存未命中时打开 VPK 解析（只读）；解析结果写入 mod_meta 表。
     */
    List<ModEntity> listMods(String addonDir);

    /**
     * 扫描并按指定顺序返回 Mod 列表。
     *
     * @param addonDir  addons 目录绝对路径
     * @param sort      排序字段：文件名 / 更新时间 / 加载顺序；null 按文件名
     * @param ascending true 正序 / false 倒序；加载顺序下未列入 addonlist 的条目固定排最后
     * @return 排序后的 Mod 实体列表
     * @throws IllegalArgumentException addons 目录不存在
     * @throws java.io.UncheckedIOException 目录无法读取
     * 副作用：缓存未命中时打开 VPK 解析（只读）；解析结果写入 mod_meta 表；加载顺序排序时读取 addonlist.txt
     */
    List<ModEntity> listMods(String addonDir, ModSortEnum sort, boolean ascending);

    /**
     * 切换启用状态：根目录 <-> disabled；workshop 文件必须先转移，不允许直接启停。
     *
     * @param addonDir addons 目录绝对路径
     * @param fileName 文件名（仅 base name，必须 .vpk 结尾）
     * @return 切换后的 Mod 实体
     * @throws IllegalArgumentException 目录无效或文件名非法（含路径分隔符/非 .vpk）
     * @throws IllegalStateException 创意工坊文件、或目标位置已有同名文件
     * @throws IOException 文件不存在或移动失败
     * 副作用：移动 VPK 文件及其同名伴随文件（预览图/.meta），移动是原子的（ATOMIC_MOVE）。
     */
    ModEntity toggle(String addonDir, String fileName) throws IOException;

    /**
     * 将 workshop 下的 VPK 及其同名伴随文件转移到 addons 根目录。
     *
     * <p>转移后文件位于根目录，即处于启用状态；目标是 workshop 专属操作，
     * 已存在于根目录 / disabled 的文件不允许调用。
     *
     * @param addonDir addons 目录绝对路径
     * @param fileName 文件名（仅 base name，必须 .vpk 结尾）
     * @return 转移后的 Mod 实体（位置为根目录）
     * @throws IllegalArgumentException 目录无效或文件名非法
     * @throws IllegalStateException 源文件不在 workshop、或根目录已有同名文件
     * @throws IOException 文件不存在或移动失败
     * 副作用：移动 VPK、预览图与 .meta 伴随文件，VPK 移动为 ATOMIC_MOVE。
     */
    ModEntity transferFromWorkshop(String addonDir, String fileName) throws IOException;

    /**
     * 重命名 Mod 文件：保持所在目录不变，同步迁移同名伴随文件、标签索引与 addonlist 条目。
     *
     * <p>创意工坊文件名包含工坊 ID，重命名会破坏工坊识别，因此拒绝操作。
     *
     * @param addonDir    addons 目录绝对路径
     * @param fileName    原文件名（仅 base name，必须 .vpk 结尾）
     * @param newFileName 新文件名（仅 base name，必须 .vpk 结尾）
     * @return 重命名后的 Mod 实体
     * @throws IllegalArgumentException 目录无效、文件名非法、新旧文件名相同
     * @throws IllegalStateException    工坊文件、目标位置已存在同名文件
     * @throws IOException              文件不存在或移动失败
     * 副作用：移动 VPK 与伴随文件；更新标签索引键；改写 addonlist.txt 中的条目名
     */
    ModEntity rename(String addonDir, String fileName, String newFileName) throws IOException;

    /**
     * 批量启用/禁用：逐个切换，单个失败不影响其余，逐项返回结果
     * workshop 文件在 toggle 内会被拒绝并返回失败原因
     *
     * @param addonDir addons 目录绝对路径
     * @param enable true 启用 / false 禁用
     * @param fileNames 待操作文件名列表
     * @return 与入参一一对应的结果
     * @throws IllegalArgumentException addons 目录无效（单项异常不会中断批量）
     * 副作用：逐个移动 VPK 及伴随文件。
     */
    List<BatchOpResult> batchToggle(String addonDir, boolean enable, List<String> fileNames);

    /**
     * 把选中的 Mod 移动到用户指定的目录（移出 addons，游戏不再加载）。
     *
     * <p>与启停不同：目标目录可以是任意位置，移动后文件已不在 addons 中，
     * 因此同步清理标签索引、解析缓存与 addonlist 条目。
     *
     * @param addonDir  addons 目录绝对路径
     * @param fileNames 待移动的 .vpk 文件名列表（仅 base name）
     * @param targetDir 目标目录绝对路径，不存在时自动创建
     * @return 成功数与逐项失败说明；单个失败不影响其余
     * @throws IllegalArgumentException addons 目录或目标目录非法、文件列表为空
     * 副作用：移动 VPK 及其同名伴随文件到目标目录；清理 SQLite 索引与 addonlist 条目。
     */
    ModMoveResult moveToDirectory(String addonDir, List<String> fileNames, String targetDir) throws IOException;
}
