package net.kick.bis.domain.vpk.model.valobj;

/*
 * 文件职责：VPK 内 .phy 物理碰撞文件的只读信息。
 * 所属领域：vpk。
 * 边界：只描述文件头与碰撞体参数，不包含碰撞网格本体。
 */

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

/**
 * PHY 物理碰撞文件信息。
 *
 * <p>.phy 保存模型用于物理与射击判定的碰撞体。碰撞网格本体是引擎私有的 IVPS 压缩格式，
 * 这里只解析文件头、每个碰撞体的数据长度，以及文件末尾的可读参数文本。
 *
 * <p>生命周期：单次请求内的不可变值对象。
 * 线程安全：列表只读使用，不在服务层缓存。
 */
@Getter
@AllArgsConstructor
public final class VpkPhyInfo {

    /** VPK 内部路径 */
    private final String path;

    /** 文件大小（字节） */
    private final long fileSize;

    /** 文件头长度，固定为 16 */
    private final int headerSize;

    /** 格式标识，实测 L4D2 文件为 0 */
    private final int id;

    /** 碰撞体数量 */
    private final int solidCount;

    /** 校验值，与同名 .mdl 的校验值一致时说明二者属于同一个模型 */
    private final long checksum;

    /** 是否解析成功 */
    private final boolean decodable;

    /** 无法解析时的原因说明；成功时为 null */
    private final String reason;

    /** editparams 里的总质量；文本未写时为 null */
    private final Double totalMass;

    /** editparams 里的根骨骼名；文本未写时为 null */
    private final String rootName;

    /** 碰撞体列表 */
    private final List<VpkPhySolid> solids;
}
