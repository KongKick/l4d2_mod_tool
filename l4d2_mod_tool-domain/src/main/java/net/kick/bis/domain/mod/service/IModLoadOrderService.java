package net.kick.bis.domain.mod.service;

import net.kick.bis.domain.mod.model.valobj.ModLoadOrder;
import net.kick.bis.domain.mod.model.valobj.ModLoadOrderEntry;

import java.io.IOException;
import java.util.List;

/**
 * addonlist.txt 加载顺序读写。
 *
 * <p>文件职责：addons 目录上一级的 addonlist.txt 是 L4D2 的加载顺序配置，
 * 本服务负责按游戏可识别的编码读取与写回，并在保存时清理失效条目。
 * <p>所属领域：mod（Mod 管理）。
 */
public interface IModLoadOrderService {

    /**
     * 读取当前加载顺序。
     *
     * @param addonDir addons 目录绝对路径
     * @return 是否存在 addonlist.txt 与条目顺序；文件不存在时 exists=false、names 为空
     * @throws IOException 文件读取失败
     * 副作用：只读磁盘，不修改文件。
     */
    ModLoadOrder read(String addonDir) throws IOException;

    /**
     * 按给定顺序重写 addonlist.txt。
     *
     * <p>已有条目沿用原启用值（0/1），新条目写 1；请求中未出现但仍存在于
     * addons 根目录或 workshop 的旧条目追加到末尾；失效条目（文件已删除或只在 disabled 中）会被丢弃。
     *
     * @param addonDir  addons 目录绝对路径
     * @param fileNames 目标顺序的 VPK 文件名（仅 base name）
     * @throws IllegalArgumentException 顺序为空、文件名非法或目标编码无法表示文件名
     * @throws IOException              文件读写失败
     * 副作用：写入（必要时新建）addons 上一级的 addonlist.txt，保留原文件编码。
     */
    void save(String addonDir, List<String> fileNames) throws IOException;

    /**
     * 文件改名时同步替换 addonlist.txt 中的条目名。
     *
     * <p>保留条目原位置与启用值（0/1）以及文件原编码；文件不存在或条目未命中时不做任何事。
     *
     * @param addonDir  addons 目录绝对路径
     * @param oldName   旧 VPK 文件名
     * @param newName   新 VPK 文件名
     * @throws IOException 文件读写失败
     * 副作用：改写 addons 上一级的 addonlist.txt
     */
    void renameEntry(String addonDir, String oldName, String newName) throws IOException;

    /**
     * Mod 文件被删除时移除 addonlist.txt 中的对应条目。
     *
     * <p>保留其余条目的顺序、启用值（0/1）以及文件原编码；文件不存在或条目未命中时不做任何事。
     *
     * @param addonDir addons 目录绝对路径
     * @param fileName 被删除的 VPK 文件名
     * @throws IOException 文件读写失败
     * 副作用：改写 addons 上一级的 addonlist.txt
     */
    void removeEntry(String addonDir, String fileName) throws IOException;

    /**
     * 查询某个文件在 addonlist.txt 中的条目位置与启用值。
     *
     * @param addonDir addons 目录绝对路径
     * @param fileName VPK 文件名
     * @return 条目；文件不存在于 addonlist 时返回 null
     * @throws IOException 文件读取失败
     * 副作用：只读磁盘
     */
    ModLoadOrderEntry findEntry(String addonDir, String fileName) throws IOException;

    /**
     * 把条目按原位置插回 addonlist.txt（删除后恢复时使用）。
     *
     * <p>保留文件原编码与其余条目顺序；同一文件名已存在时不重复插入。
     * 原位置超出当前条目数时追加到末尾。
     *
     * @param addonDir addons 目录绝对路径
     * @param entry    待插入条目（文件名、启用值、原位置）
     * @throws IOException 文件读写失败
     * 副作用：改写 addons 上一级的 addonlist.txt
     */
    void insertEntry(String addonDir, ModLoadOrderEntry entry) throws IOException;
}
