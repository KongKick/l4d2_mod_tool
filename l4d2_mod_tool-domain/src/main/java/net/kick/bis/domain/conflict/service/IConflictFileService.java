package net.kick.bis.domain.conflict.service;

/*
 * 文件职责：冲突文件中任意格式条目的预览、替换与导出领域服务契约。
 * 所属领域：conflict。
 * 边界：所有方法都接收冲突组给出的 vpkPath（绝对路径），由实现按 addons 根目录 /
 * workshop 范围校验；复用的是 VPK 领域现有的解码与编辑会话能力。
 */

import net.kick.bis.domain.conflict.model.valobj.ConflictFileInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkBspPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkCommitResult;
import net.kick.bis.domain.vpk.model.valobj.VpkFileData;
import net.kick.bis.domain.vpk.model.valobj.VpkModelPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkNavPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkPcfPreview;
import net.kick.bis.domain.vpk.model.valobj.VpkPhyInfo;
import net.kick.bis.domain.vpk.model.valobj.VpkVtfPreview;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;

public interface IConflictFileService {

    /** 读取条目基础信息：体积、是否外部卷、实际大小写路径 */
    ConflictFileInfo info(Path addonDir, String vpkPath, String filePath) throws IOException;

    /** 读取条目原始字节（图片/音频/二进制预览） */
    VpkFileData file(Path addonDir, String vpkPath, String filePath, int maxBytes) throws IOException;

    /** 解析 .vtf 贴图为 PNG 预览 */
    VpkVtfPreview vtf(Path addonDir, String vpkPath, String filePath) throws IOException;

    /** 解析 .pcf 粒子文件结构预览 */
    VpkPcfPreview pcf(Path addonDir, String vpkPath, String filePath) throws IOException;

    /** 解析 .bsp 地图结构预览 */
    VpkBspPreview bsp(Path addonDir, String vpkPath, String filePath) throws IOException;

    /** 解析 .nav 导航网格预览 */
    VpkNavPreview nav(Path addonDir, String vpkPath, String filePath) throws IOException;

    /** 解析模型（.mdl/.vvd/.vtx）元信息 */
    VpkModelPreview model(Path addonDir, String vpkPath, String filePath) throws IOException;

    /** 读取模型 LOD0 网格二进制 */
    byte[] modelMesh(Path addonDir, String vpkPath, String filePath) throws IOException;

    /** 读取模型材质引用的基础贴图（跨 VPK 查找并解码 PNG） */
    VpkVtfPreview modelTexture(Path addonDir, String vpkPath, String texturePath) throws IOException;

    /** 解析 .phy 物理碰撞信息 */
    VpkPhyInfo phy(Path addonDir, String vpkPath, String filePath) throws IOException;

    /**
     * 用上传文件替换指定 VPK 中的条目并立即提交重建（自动生成 .bak 备份，只影响该 VPK）。
     *
     * @param input 上传内容
     * @param size  声明大小，小于 0 表示未知
     */
    VpkCommitResult replace(Path addonDir, String vpkPath, String filePath,
                            InputStream input, long size) throws IOException;

    /** 把 .nuc 解密后导出为 .nut 文件（只读 VPK，不修改原归档） */
    String exportNut(Path addonDir, String vpkPath, String filePath, String targetPath) throws IOException;

    /** 把模型 LOD0 网格导出为 OBJ 文件（只读 VPK，不修改原归档） */
    String exportObj(Path addonDir, String vpkPath, String filePath, String targetPath) throws IOException;
}