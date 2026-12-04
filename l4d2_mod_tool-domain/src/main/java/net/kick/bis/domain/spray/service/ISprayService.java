package net.kick.bis.domain.spray.service;

import net.kick.bis.domain.spray.model.valobj.SprayExportResult;
import net.kick.bis.domain.spray.model.valobj.SprayInstallResult;
import net.kick.bis.domain.spray.model.valobj.SprayPreview;

import java.io.IOException;

public interface ISprayService {

    /**
     * 生成喷漆预览（原始图片的 base64 data URL）。
     *
     * @param sourcePath 本地图片路径
     * @return 文件名、data URL 与原始宽高
     * @throws IllegalArgumentException 路径为空/文件不存在/不是图片/超过 25MB
     * @throws IOException 读取文件失败
     * 副作用：只读图片；整张图片与 base64 都会驻留内存
     */
    SprayPreview preview(String sourcePath) throws IOException;

    /**
     * 生成 VTF/VMT 并导出到目标文件夹，文件重名时自动追加序号。
     *
     * @param sourcePath 本地图片路径
     * @param size       输出边长，仅支持 64/128/256/512/1024
     * @param name       纹理名（非法字符替换为下划线）
     * @param targetDir  已存在的导出目录
     * @return 输出目录、最终文件名与 .vtf/.vmt 路径
     * @throws IllegalArgumentException 图片/尺寸/目录/名称不合法
     * @throws IOException 读取图片或写文件失败
     * 副作用：在 targetDir 写入两个文件（不覆盖同名文件）
     */
    SprayExportResult export(String sourcePath, int size, String name, String targetDir) throws IOException;

    /**
     * 把喷漆写入临时目录的 logos 路径，再打包成 addons 下的 VPK，结束后清理临时目录。
     *
     * @param sourcePath  本地图片路径
     * @param size        输出边长（64/128/256/512/1024）
     * @param name        纹理名
     * @param packageName VPK 基础名，空则沿用纹理名
     * @param addonDir    addons 根目录（必须已存在）
     * @return 包名、VPK 输出路径与文件计数
     * @throws IllegalArgumentException 图片/尺寸/目录/名称不合法
     * @throws IOException 图片读写、打包或临时目录操作失败
     * 副作用：创建并删除系统临时目录；在 addonDir 生成 VPK
     */
    SprayInstallResult install(String sourcePath, int size, String name,
                               String packageName, String addonDir) throws IOException;
}
