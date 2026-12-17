package net.kick.bis.domain.vpk.service.support;

/*
 * 文件职责：把解码后的模型 LOD0 网格写成 Wavefront OBJ 文本文件。
 * 所属领域：vpk。
 * 关键依赖：仅 JDK（BufferedWriter），不依赖 Spring。
 * 边界：只写调用方指定的目标文件，不读取也不修改 VPK。
 */

import net.kick.bis.domain.vpk.model.valobj.VpkModelMesh;
import net.kick.bis.domain.vpk.model.valobj.VpkModelPreview;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * 模型 OBJ 导出器。
 *
 * <p>导出内容：全部 Body 部件与模型变体的 LOD0 网格，按网格分组并标注材质名。
 * 坐标从 Source 的 Z 轴向上换算成 OBJ 惯用的 Y 轴向上（绕 X 轴旋转 -90°，不产生镜像）：
 * {@code (x, y, z) -> (x, z, -y)}，UV 的纵轴同步翻转。
 *
 * <p>不随 OBJ 输出 .mtl 与贴图：材质名只作为分组标识，贴图仍在 VPK 里。
 *
 * <p>生命周期：静态工具类，禁止实例化。
 * 线程安全：无状态。
 */
public final class VpkModelObjWriter {

    private static final int VVD_VERTEX_POS = 16;
    private static final int VVD_VERTEX_NORMAL = 28;
    private static final int VVD_VERTEX_UV = 40;

    private VpkModelObjWriter() {
    }

    /**
     * 写出 OBJ 文件（覆盖已存在的目标文件）。
     *
     * @param result 解码成功的模型
     * @param target 目标文件路径
     * @throws IOException 模型不可导出、目标文件无法写入时抛出
     * 副作用：创建或覆盖 target 文件。
     */
    public static void write(VpkModelDecoder.Result result, Path target) throws IOException {
        VpkModelPreview preview = result.preview();
        if (!result.decodable() || result.geometries().isEmpty()) {
            throw new IOException(preview.getReason() == null ? "模型没有可导出的网格" : preview.getReason());
        }
        byte[] vvd = result.vvd();
        try (BufferedWriter out = Files.newBufferedWriter(target, StandardCharsets.UTF_8)) {
            out.write("# Exported by L4D2 Mod Tool (LOD0, bind pose)\n");
            out.write("# Source: " + preview.getMdlPath() + "\n");
            out.write("# Triangles: " + preview.getTriangleCount() + "  Bones: " + preview.getBoneCount() + "\n");
            out.write("# Coordinates converted to Y-up\n");
            out.write("o " + objName(preview.getModelName().isEmpty()
                    ? "model" : preview.getModelName()) + "\n");

            // 顶点、UV、法线按网格顺序连续编号，OBJ 下标从 1 开始，面按网格分组引用
            int vertexCursor = 0;
            for (VpkModelDecoder.Geometry geometry : result.geometries()) {
                int count = geometry.mesh().getVertexCount();
                for (int i = 0; i < count; i++) {
                    int offset = result.vertexOffset(geometry.vertexBase() + i);
                    float x = readFloat(vvd, offset + VVD_VERTEX_POS);
                    float y = readFloat(vvd, offset + VVD_VERTEX_POS + 4);
                    float z = readFloat(vvd, offset + VVD_VERTEX_POS + 8);
                    out.write("v " + num(x) + " " + num(z) + " " + num(-y) + "\n");
                    out.write("vt " + num(readFloat(vvd, offset + VVD_VERTEX_UV)) + " "
                            + num(1f - readFloat(vvd, offset + VVD_VERTEX_UV + 4)) + "\n");
                    float nx = readFloat(vvd, offset + VVD_VERTEX_NORMAL);
                    float ny = readFloat(vvd, offset + VVD_VERTEX_NORMAL + 4);
                    float nz = readFloat(vvd, offset + VVD_VERTEX_NORMAL + 8);
                    double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
                    if (length < 1e-6) {
                        nx = 0f;
                        ny = 1f;
                        nz = 0f;
                    } else {
                        nx /= length;
                        ny /= length;
                        nz /= length;
                    }
                    out.write("vn " + num(nx) + " " + num(nz) + " " + num(-ny) + "\n");
                }
                vertexCursor += count;
            }

            vertexCursor = 0;
            for (VpkModelDecoder.Geometry geometry : result.geometries()) {
                VpkModelMesh mesh = geometry.mesh();
                int part = vertexCursor + 1;
                String groupName = objName(preview.getParts().stream()
                        .filter(p -> p.getBodypartIndex() == mesh.getBodypartIndex()
                                && p.getModelIndex() == mesh.getModelIndex())
                        .map(p -> p.getBodypartName() + "_" + p.getModelName())
                        .findFirst().orElse("part")) + "_mesh" + mesh.getMeshIndex();
                out.write("g " + groupName + "\n");
                out.write("usemtl " + objName(mesh.getMaterialName().isEmpty()
                        ? "material_" + mesh.getMaterialIndex() : mesh.getMaterialName()) + "\n");
                int[] triangles = geometry.localIndices();
                StringBuilder line = new StringBuilder(128);
                for (int t = 0; t + 2 < triangles.length; t += 3) {
                    line.setLength(0);
                    line.append("f");
                    for (int c = 0; c < 3; c++) {
                        int index = part + triangles[t + c];
                        line.append(' ').append(index).append('/').append(index).append('/').append(index);
                    }
                    line.append('\n');
                    out.write(line.toString());
                }
                vertexCursor += mesh.getVertexCount();
            }
        } catch (IOException e) {
            throw new IOException("写入 OBJ 文件失败：" + e.getMessage(), e);
        }
    }

    private static float readFloat(byte[] data, int offset) {
        float value = Float.intBitsToFloat((data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8)
                | ((data[offset + 2] & 0xFF) << 16) | ((data[offset + 3] & 0xFF) << 24));
        return Float.isFinite(value) ? value : 0f;
    }

    private static String num(float value) {
        return String.format(Locale.ROOT, "%.6f", value);
    }

    /** OBJ 名称里只保留字母、数字、下划线和点，避免空格破坏行格式 */
    private static String objName(String value) {
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isLetterOrDigit(c) || c == '_' || c == '.' || c == '-') {
                sb.append(c);
            }
        }
        return sb.isEmpty() ? "unnamed" : sb.toString();
    }
}
