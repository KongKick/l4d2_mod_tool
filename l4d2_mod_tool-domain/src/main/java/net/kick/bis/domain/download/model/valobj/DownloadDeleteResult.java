package net.kick.bis.domain.download.model.valobj;

/*
 * 文件职责：单次删除操作的结果（值对象）。
 * 所属领域：download。
 * 关键依赖：FileLocateCandidate。
 * 数据来源/去向：由 DownloadService#delete 组装，经 trigger 层 Converter 转 DTO 返回前端。
 */

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * 删除结果。
 *
 * <p>区分四种结局：已删除、需要用户选择候选、文件不存在、失败。
 * 前端据 needChoose / deleted 决定弹窗还是提示。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DownloadDeleteResult {

    /** 是否确实删除了文件（移入回收站也算删除） */
    private boolean deleted;

    /** 是否命中多个候选，需要用户选择 */
    private boolean needChoose;

    /** 实际删除 / 候选的文件路径列表 */
    @Builder.Default
    private List<FileLocateCandidate> candidates = new ArrayList<>();

    /** 提示信息（中文），提供给前端直接展示 */
    private String message;
}
