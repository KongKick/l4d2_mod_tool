package net.kick.bis.domain.download.model.valobj;

/*
 * 文件职责：删除定位命中的候选文件（值对象）。
 * 所属领域：download。
 * 关键依赖：无。
 * 数据来源/去向：由责任链各节点返回，交给 trigger 层转 DTO；多个候选时由用户选择。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 候选文件。
 *
 * <p>一个任务可能命中多个候选（例如同一工坊 ID 同时存在根目录与禁用目录两份），
 * 此时不自动删除，返回给前端让用户选择。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FileLocateCandidate {

    /** 命中方式 */
    public enum MatchReason {
        /** 库里记录的路径仍有效 */
        RECORDED_PATH("记录路径"),
        /** 同名文件（可能在根目录 / 禁用 / 工坊目录） */
        SAME_NAME("同名文件"),
        /** 内容指纹（大小 + 修改时间）一致，文件名可能已被改掉 */
        IDENTITY("身份指纹"),
        /** 同来源标识通配（如工坊 ID 前缀） */
        SOURCE_PATTERN("来源匹配"),
        /** 仅大小一致（指纹不足时的兜底） */
        SIZE_ONLY("大小匹配");

        private final String desc;

        MatchReason(String desc) {
            this.desc = desc;
        }

        public String getDesc() {
            return desc;
        }
    }

    /** 文件绝对路径 */
    private String path;

    /** 文件名（含扩展名） */
    private String fileName;

    /** 文件大小，单位字节 */
    private long sizeBytes;

    /** 命中方式 */
    private MatchReason reason;

    /** 是否高可信（唯一且依据明确）：true 可自动删除，false 需用户确认 */
    private boolean confident;
}
