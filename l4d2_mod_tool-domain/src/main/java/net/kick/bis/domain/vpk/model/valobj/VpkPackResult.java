package net.kick.bis.domain.vpk.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * VPK 打包结果，返回输出路径与打包文件数量。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VpkPackResult {

    /** 打包源目录绝对路径（回显请求参数），便于前端展示 */
    private String sourceDir;
    /** 生成的 .vpk 文件绝对路径，必有值（成功时才返回本对象）；输出固定为 VPK v1 格式 */
    private String outputPath;
    /** 源目录下递归收集到的文件总数，单位：个；包含未写入条目的文件 */
    private int totalFiles;
    /** 实际写入 VPK 目录树的文件数，单位：个；≤ totalFiles */
    private int packedFiles;
}
