package net.kick.bis.domain.vpk.service;

import net.kick.bis.domain.vpk.model.valobj.VpkPackResult;
import net.kick.bis.domain.vpk.model.valobj.VpkUnpackResult;

import java.io.IOException;

public interface IVpkService {

    /**
     * 解包单文件 VPK 到目标目录下的同名新建文件夹，外部归档条目跳过不报错。
     *
     * @param vpkPath    源 .vpk 路径
     * @param targetRoot 已存在的目标根目录
     * @return 新建目录路径与 total/extracted/skipped 计数
     * @throws IllegalArgumentException 路径为空、扩展名不符、源/目标不存在
     * @throws IOException 读取归档或写文件失败
     * 副作用：在 targetRoot 下创建新目录并写出全部条目（拦截绝对路径与 .. 穿越）
     */
    VpkUnpackResult unpack(String vpkPath, String targetRoot) throws IOException;

    /**
     * 递归收集目录内文件，构建 v1 VPK 目录树并顺序写入数据块。
     *
     * @param sourceDir  已存在的源目录
     * @param outputDir  已存在的输出目录
     * @param outputName 输出文件名（不含扩展名），空则用源目录名
     * @return 输出路径与文件计数
     * @throws IllegalArgumentException 目录为空/不存在、文件超过 v1 的 4GB 偏移限制
     * @throws IOException 读文件或写输出失败（失败时会删除半成品 .vpk）
     * 副作用：在 outputDir 生成 .vpk 文件（同名时追加序号）
     */
    VpkPackResult pack(String sourceDir, String outputDir, String outputName) throws IOException;
}
