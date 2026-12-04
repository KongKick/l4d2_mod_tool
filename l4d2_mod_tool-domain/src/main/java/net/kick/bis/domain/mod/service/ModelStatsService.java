package net.kick.bis.domain.mod.service;

/*
 * 文件职责：工具箱「模型面数检测」，读取 VPK 内 models/*.mdl 及同名 .vvd / .dx90.vtx，统计顶点数与三角面数。
 * 关键依赖：领域层 ModManageService（列出 Mod）与 VpkArchive（按条目读取字节）。
 * 数据流：addons 目录 → 列出非 disabled 的 Mod → 线程池并行 → 每个 VPK 解析模型 → 汇总/排序后返回 ModelStatsResultDTO。
 */

import lombok.extern.slf4j.Slf4j;
import net.kick.bis.domain.mod.model.entity.ModEntity;
import net.kick.bis.domain.mod.model.valobj.ModModelStats;
import net.kick.bis.domain.mod.model.valobj.ModelStat;
import net.kick.bis.domain.mod.model.valobj.ModelStatsResult;
import net.kick.bis.domain.vpk.service.support.VpkArchive;
import net.kick.bis.types.common.FileTypeConstants;
import net.kick.bis.types.enums.ModLocationEnum;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * 工具箱：模型面数检测。
 *
 * <p>对 addons 根目录与 workshop 下的每个 VPK，读取 models/ 下的 .mdl，
 * 再解析同名 .vvd（LOD0 顶点数）与 .dx90.vtx（LOD0 三角面数）。
 *
 * <p>生命周期：Spring 单例（@Component），但内部手工 new 了一个领域服务实例。
 * 线程安全：本类无可变字段；每轮 scan 自建固定大小线程池（最多 4 线程）并在 finally 中关闭。
 *
 * <p>持有的可变状态：无（VVD/VTX 常量均为 static final）。
 */
@Slf4j
@Service
public class ModelStatsService implements IModelStatsService{

    private static final int VVD_FILE_ID = 0x56534449;
    private static final int VVD_FILE_VERSION = 4;
    private static final int VTX_FILE_VERSION = 7;

    private static final int VTX_HEADER_SIZE = 36;
    private static final int VTX_BODY_PART_SIZE = 8;
    private static final int VTX_MODEL_SIZE = 8;
    private static final int VTX_MODEL_LOD_SIZE = 12;
    private static final int VTX_MESH_SIZE = 9;
    private static final int VTX_STRIP_GROUP_SIZE = 25;
    private static final int VTX_STRIP_SIZE = 27;
    private static final int VTX_STRIP_IS_TRI_STRIP = 0x02;

    private static final int WORKER_LIMIT = 4;

    @Autowired
    private IModManageService modManageService;

    /**
     * 扫描全部 Mod 的 VPK，用线程池并行解析模型并汇总顶点/三角面统计。
     *
     * @param addonDir addons 根目录
     * @return 汇总统计与逐 Mod 明细（按三角面数降序）；目录无效时由领域层抛 IllegalArgumentException
     * 异常：IllegalArgumentException（目录无效）；单个 VPK 解析失败只写入该条 message
     * 副作用：只读磁盘；临时创建线程池，结束时 shutdownNow 并等待最多 3 秒
     */
    @Override
    public ModelStatsResult scan(String addonDir) {
        long start = System.currentTimeMillis();
        List<ModEntity> mods = modManageService.listMods(addonDir).stream()
                .filter(mod -> StringUtils.isNotBlank(mod.getFilePath()))
                .filter(mod -> mod.getLocation() != ModLocationEnum.DISABLED)
                .toList();

        List<ModModelStats> items = new ArrayList<>(mods.size());
        if (!mods.isEmpty()) {
            int workers = Math.min(WORKER_LIMIT, mods.size());
            // 每次扫描都新建线程池：任务结束即销毁，避免常驻线程，但无法跨请求复用
            ExecutorService pool = Executors.newFixedThreadPool(workers);
            try {
                List<Future<ModModelStats>> futures = new ArrayList<>(mods.size());
                for (ModEntity mod : mods) {
                    futures.add(pool.submit(() -> analyze(mod)));
                }
                for (Future<ModModelStats> future : futures) {
                    try {
                        items.add(future.get());
                    } catch (Exception e) {
                        log.warn("模型面数分析任务失败", e);
                    }
                }
            } finally {
                pool.shutdownNow();
                try {
                    pool.awaitTermination(3, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        items.sort(Comparator
                .comparingLong(ModModelStats::getTotalTriangles).reversed()
                .thenComparing(item -> StringUtils.defaultString(item.getFileName()).toLowerCase(Locale.ROOT)));

        int totalModels = items.stream().mapToInt(ModModelStats::getModelCount).sum();
        long totalVertices = items.stream().mapToLong(ModModelStats::getTotalVertices).sum();
        long totalTriangles = items.stream().mapToLong(ModModelStats::getTotalTriangles).sum();

        return ModelStatsResult.builder()
                .totalMods(items.size())
                .totalModels(totalModels)
                .totalVertices(totalVertices)
                .totalTriangles(totalTriangles)
                .durationMs(System.currentTimeMillis() - start)
                .items(items)
                .build();
    }

    private ModModelStats analyze(ModEntity mod) {
        List<ModelStat> models = new ArrayList<>();
        ModModelStats.ModModelStatsBuilder builder = ModModelStats.builder()
                .fileName(mod.getFileName())
                .filePath(mod.getFilePath())
                .title(mod.getDisplayTitle())
                .location(mod.getLocation())
                .models(models);

        Path path = Paths.get(mod.getFilePath());
        try (VpkArchive archive = VpkArchive.open(path)) {
            Map<String, VpkArchive.Entry> byPath = new HashMap<>();
            for (VpkArchive.Entry entry : archive.entries()) {
                byPath.putIfAbsent(normalize(entry.path()), entry);
            }

            for (VpkArchive.Entry entry : archive.entries()) {
                String normalized = normalize(entry.path());
                if (!normalized.startsWith("models/") || !normalized.endsWith(FileTypeConstants.mdl())) {
                    continue;
                }
                models.add(analyzeModel(archive, byPath, entry, normalized));
            }
        } catch (IOException e) {
            builder.message("读取 VPK 失败：" + e.getMessage());
        } catch (Exception e) {
            builder.message("分析失败：" + e.getMessage());
        }

        int modelCount = models.size();
        long vertices = models.stream().mapToLong(ModelStat::getVertices).sum();
        long triangles = models.stream().mapToLong(ModelStat::getTriangles).sum();
        return builder
                .modelCount(modelCount)
                .totalVertices(vertices)
                .totalTriangles(triangles)
                .build();
    }

    /** 解析单个 .mdl：按 LOD0 读取 .vvd 顶点数与 .dx90.vtx 三角面数，缺失时记录提示 */
    private ModelStat analyzeModel(VpkArchive archive, Map<String, VpkArchive.Entry> byPath,
                                      VpkArchive.Entry mdlEntry, String normalizedMdlPath) {
        String base = normalizedMdlPath.substring(0, normalizedMdlPath.length() - 4);
        ModelStat.ModelStatBuilder builder = ModelStat.builder()
                .path(mdlEntry.path())
                .vvdPath(base + FileTypeConstants.vvd())
                .vtxPath(base + FileTypeConstants.dx90Vtx());
        StringBuilder message = new StringBuilder();
        int vertices = 0;
        int triangles = 0;

        VpkArchive.Entry vvdEntry = byPath.get(base + FileTypeConstants.vvd());
        if (vvdEntry == null) {
            appendMessage(message, "缺少 .vvd");
        } else {
            try {
                byte[] data = archive.read(vvdEntry);
                if (data == null) {
                    appendMessage(message, "VVD 位于外部归档，无法读取");
                } else {
                    vertices = parseVvdVertexCount(data);
                }
            } catch (Exception e) {
                appendMessage(message, "解析 .vvd 失败: " + e.getMessage());
            }
        }

        VpkArchive.Entry vtxEntry = byPath.get(base + FileTypeConstants.dx90Vtx());
        if (vtxEntry == null) {
            appendMessage(message, "缺少 .dx90.vtx");
        } else {
            try {
                byte[] data = archive.read(vtxEntry);
                if (data == null) {
                    appendMessage(message, "VTX 位于外部归档，无法读取");
                } else {
                    triangles = parseVtxTriangles(data);
                }
            } catch (Exception e) {
                appendMessage(message, "解析 .dx90.vtx 失败: " + e.getMessage());
            }
        }

        return builder
                .vertices(vertices)
                .triangles(triangles)
                .message(message.length() == 0 ? null : message.toString())
                .build();
    }

    // ==================== VVD / VTX 解析 ====================

    private int parseVvdVertexCount(byte[] data) {
        requireRange(data, 0, 20);
        // VVD 头：0 标识 'IDSV'(0x56534449)，4 版本=4，12 LOD 数，16 LOD0 顶点数
        if (i32(data, 0) != VVD_FILE_ID) {
            throw new IllegalArgumentException("VVD 标识无效");
        }
        int version = i32(data, 4);
        if (version != VVD_FILE_VERSION) {
            throw new IllegalArgumentException("VVD 版本不支持: " + version);
        }
        int numLods = i32(data, 12);
        if (numLods <= 0 || numLods > 8) {
            throw new IllegalArgumentException("LOD 数量无效");
        }
        int vertices = i32(data, 16);
        if (vertices < 0) {
            throw new IllegalArgumentException("LOD0 顶点数无效");
        }
        return vertices;
    }

    private int parseVtxTriangles(byte[] data) {
        requireRange(data, 0, VTX_HEADER_SIZE);
        int version = i32(data, 0);
        if (version != VTX_FILE_VERSION) {
            throw new IllegalArgumentException("VTX 版本不支持: " + version);
        }
        int bodyPartCount = parseVtxBodyPartCount(data);
        int bodyPartOffset = i32(data, 32);
        int triangles = 0;

        for (int bodyPart = 0; bodyPart < bodyPartCount; bodyPart++) {
            // bodyPart 相对自身偏移存放 modelCount 与 modelOffset，后续 model/lod/mesh/stripGroup 层层相对偏移
            int bodyPartOff = bodyPartOffset + bodyPart * VTX_BODY_PART_SIZE;
            requireRange(data, bodyPartOff, VTX_BODY_PART_SIZE);
            int modelCount = i32(data, bodyPartOff);
            int modelOffset = i32(data, bodyPartOff + 4);
            if (modelCount < 0 || modelCount > 4096) {
                throw new IllegalArgumentException("model 数量无效");
            }
            for (int model = 0; model < modelCount; model++) {
                int modelOff = bodyPartOff + modelOffset + model * VTX_MODEL_SIZE;
                requireRange(data, modelOff, VTX_MODEL_SIZE);
                int numLods = i32(data, modelOff);
                int lodOffset = i32(data, modelOff + 4);
                if (numLods <= 0) {
                    continue;
                }
                triangles += parseVtxModelTriangles(data, modelOff + lodOffset);
            }
        }
        return triangles;
    }

    private int parseVtxBodyPartCount(byte[] data) {
        int count = i32(data, 28);
        if (count >= 0 && count <= 4096) {
            return count;
        }
        // 个别第三方编译的 VTX 高字节有垃圾数据，退回低字节
        requireRange(data, 28, 1);
        int fallback = data[28] & 0xFF;
        if (fallback > 0 && fallback <= 4096) {
            return fallback;
        }
        throw new IllegalArgumentException("bodypart 数量无效");
    }

    private int parseVtxModelTriangles(byte[] data, int lodOff) {
        requireRange(data, lodOff, VTX_MODEL_LOD_SIZE);
        int meshCount = i32(data, lodOff);
        int meshOffset = i32(data, lodOff + 4);
        if (meshCount < 0 || meshCount > 65536) {
            throw new IllegalArgumentException("mesh 数量无效");
        }
        int triangles = 0;
        for (int mesh = 0; mesh < meshCount; mesh++) {
            int meshOff = lodOff + meshOffset + mesh * VTX_MESH_SIZE;
            requireRange(data, meshOff, VTX_MESH_SIZE);
            int stripGroupCount = i32(data, meshOff);
            int stripGroupOffset = i32(data, meshOff + 4);
            if (stripGroupCount < 0 || stripGroupCount > 65536) {
                throw new IllegalArgumentException("stripgroup 数量无效");
            }
            for (int group = 0; group < stripGroupCount; group++) {
                int groupOff = meshOff + stripGroupOffset + group * VTX_STRIP_GROUP_SIZE;
                triangles += parseVtxStripGroupTriangles(data, groupOff);
            }
        }
        return triangles;
    }

    private int parseVtxStripGroupTriangles(byte[] data, int groupOff) {
        requireRange(data, groupOff, VTX_STRIP_GROUP_SIZE);
        int numIndices = i32(data, groupOff + 8);
        int numStrips = i32(data, groupOff + 16);
        int stripOffset = i32(data, groupOff + 20);
        if (numIndices < 0 || numStrips < 0 || numStrips > 65536) {
            throw new IllegalArgumentException("strip 数据无效");
        }
        if (numStrips == 0 && numIndices > 0) {
            return numIndices / 3;
        }
        int triangles = 0;
        for (int strip = 0; strip < numStrips; strip++) {
            int stripOff = groupOff + stripOffset + strip * VTX_STRIP_SIZE;
            requireRange(data, stripOff, VTX_STRIP_SIZE);
            int stripIndices = i32(data, stripOff);
            if (stripIndices < 0) {
                throw new IllegalArgumentException("strip index 数量无效");
            }
            int flags = data[stripOff + 18] & 0xFF;
            if ((flags & VTX_STRIP_IS_TRI_STRIP) != 0) {
                // 三角带：n 个索引产生 n-2 个三角形
                triangles += Math.max(0, stripIndices - 2);
            } else {
                // 索引列表：每 3 个索引一个三角形
                triangles += stripIndices / 3;
            }
        }
        return triangles;
    }

    private void requireRange(byte[] data, int offset, int size) {
        if (offset < 0 || size < 0 || offset > data.length - size) {
            throw new IllegalArgumentException("offset=" + offset + " size=" + size + " len=" + data.length);
        }
    }

    private int i32(byte[] data, int offset) {
        requireRange(data, offset, 4);
        return (data[offset] & 0xFF)
                | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16)
                | ((data[offset + 3] & 0xFF) << 24);
    }

    private String normalize(String value) {
        String normalized = value.replace('\\', '/').trim();
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        return normalized.toLowerCase(Locale.ROOT);
    }

    private void appendMessage(StringBuilder builder, String next) {
        if (builder.length() > 0) {
            builder.append("；");
        }
        builder.append(next);
    }
}
