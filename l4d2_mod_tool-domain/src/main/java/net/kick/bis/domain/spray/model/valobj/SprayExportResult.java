package net.kick.bis.domain.spray.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 喷漆导出结果，返回生成的贴图与材质文件位置。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SprayExportResult {

    /** 导出目录绝对路径（即请求的 targetDir） */
    private String outputDir;
    /** 输出基名（不含扩展名）：目标目录重名时服务端会追加 "(1)" 序号或时间戳，可能与请求的 name 不同 */
    private String fileName;
    /** 生成的 .vtf 文件绝对路径（Source 引擎贴图格式） */
    private String vtfPath;
    /** 生成的 .vmt 材质文件绝对路径（引用上面的 vtf） */
    private String vmtPath;
}
