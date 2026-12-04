package net.kick.bis.domain.vpk.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * VPK 解包结果，返回解压目录与文件统计。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkUnpackResult {

    /** 解包的源 .vpk 绝对路径（回显请求参数） */
    private String sourcePath;
    /** 实际解压目录绝对路径：targetRoot 下按 VPK 文件名新建的同名文件夹（重名时追加 (1)、(2)…） */
    private String outputDir;
    /** VPK 索引中的条目总数，单位：个 */
    private int totalFiles;
    /** 成功写出的条目数，单位：个；= totalFiles - skippedFiles */
    private int extractedFiles;
    /** 外部归档条目（xxx_001.vpk）无法从单文件解出时计入 */
    private int skippedFiles;
}
