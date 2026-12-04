package net.kick.bis.domain.mod.model.valobj;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 汇总统计与逐 Mod 明细
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ModelStatsResult{
    int totalMods; // 参与统计的 Mod 数（.vpk 文件数），单位：个
    int totalModels; // 解析成功的模型数（.mdl 数），单位：个；仅统计 LOD0
    long totalVertices; // 顶点总数，单位：个；为各 ModModelStatsDTO#totalVertices 之和
    long totalTriangles; // 三角面总数，单位：个；为各 ModModelStatsDTO#totalTriangles 之和
    long durationMs; // 扫描耗时，单位：毫秒
    List<ModModelStats> items; // 各 Mod 的明细列表，元素为 ModModelStatsDTO；解析失败的 Mod 也会出现在列表并带 message
}
